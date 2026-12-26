#!/usr/bin/env python3
"""Serves test models from this computer, to try downloads without the internet (docs/MODELS.md).

    tools/models/test_server.py prepare            # once: throwaway keys, certificate and model list
    ./gradlew assembleFossDebug -Pflowtype.modelsTest="$PWD/models-local/test-server"
    tools/models/test_server.py serve [--mbps 40]  # until interrupted
    tools/models/test_server.py prepare --version 2 # publish an update, while serving or not

The app it makes is a separate one (".modelstest") and trusts only this server. On a phone or
emulator the server is reached at https://localhost:8443 through `adb reverse tcp:8443 tcp:8443`.
"""
import argparse
import hashlib
import http.server
import json
import re
import shutil
import ssl
import subprocess
import time
from pathlib import Path

import models

FOLDER = models.ROOT / "models-local/test-server"
PORT = 8443
NETWORK = """<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="false">
        <trust-anchors><certificates src="@raw/test_server" /></trust-anchors>
    </base-config>
</network-security-config>
"""


LIST_URL = f"""<?xml version="1.0" encoding="utf-8"?>
<resources><string name="models_list_url" translatable="false">https://localhost:{PORT}/manifest.json</string></resources>
"""


def prepare(size_mb, version):
    """Version 1 ships in the test app. A later one is only published on the server, as an update."""
    files, assets, res = FOLDER / "files", FOLDER / "assets/models", FOLDER / "res"
    for folder in (files, assets, res / "raw", res / "xml", res / "values"):
        folder.mkdir(parents=True, exist_ok=True)
    if not (FOLDER / "server.key").exists():
        subprocess.run(["openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256", "-nodes",
                        "-days", "3650", "-subj", "/CN=FlowType test server", "-addext", "subjectAltName=DNS:localhost",
                        "-keyout", FOLDER / "server.key", "-out", FOLDER / "server.pem"], check=True, stderr=subprocess.DEVNULL)
    shutil.copy(FOLDER / "server.pem", res / "raw/test_server.pem")
    (res / "xml/network_security.xml").write_text(NETWORK)
    (res / "values/models_list_url.xml").write_text(LIST_URL)

    # Same models and files as the real list, with made-up contents of a handy size.
    manifest = json.loads(models.built())
    manifest["version"] = version
    for index, (file_id, file) in enumerate(manifest["files"].items()):
        size = max(100_000, file["size"] * size_mb // 3100)
        content = hashlib.shake_128(f"{file_id} {version if index == 0 else 0}".encode()).digest(1 << 20)
        data = (content * (size // len(content) + 1))[:size]
        (files / f"{file_id}-{version}").write_bytes(data)
        file.update(url=f"https://localhost:{PORT}/{file_id}-{version}", size=size, sha256=hashlib.sha256(data).hexdigest())
    if version > 1:
        shutil.copy(assets / "manifest-key.pem", files)
        assets = files
    for bundle in [*manifest["bundles"].values(), *manifest.get("languages", {}).values()]:
        bundle["minRamMb"] = 1  # emulators have less memory than voice needs
    (assets / "manifest.json").write_text(json.dumps(manifest, indent=1))
    key = FOLDER / "test-signing-key.pem"
    if not key.exists():
        (assets / "manifest-key.pem").unlink(missing_ok=True)
        original, models.ROOT = models.ROOT, Path("/nonexistent")  # a throwaway key may live in the ignored folder
        models.keygen(key, assets, encrypt=False)
        models.ROOT = original
    models.sign(key, assets)
    if version == 1:
        for name in ("manifest.json", "manifest.json.sig"):
            shutil.copy(assets / name, files)


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    rate = 0

    def do_GET(self):
        path = FOLDER / "files" / Path(self.path).name
        if not path.is_file():
            self.send_error(404)
            return
        size = path.stat().st_size
        found = re.fullmatch(r"bytes=(\d+)-", self.headers.get("Range", ""))
        start = int(found[1]) if found and int(found[1]) < size else 0
        self.send_response(206 if start else 200)
        if start:
            self.send_header("Content-Range", f"bytes {start}-{size - 1}/{size}")
        self.send_header("Content-Length", str(size - start))
        self.end_headers()
        with path.open("rb") as f:
            f.seek(start)
            while block := f.read(256 * 1024):
                try:
                    self.wfile.write(block)
                except OSError:
                    print(f"  connection lost: {path.name}", flush=True)
                    self.close_connection = True
                    return
                if self.rate:
                    time.sleep(len(block) * 8 / self.rate / 1e6)

    def log_message(self, text, *args):
        print(f"{text % args}  range={self.headers.get('Range')} agent={self.headers.get('User-Agent')}", flush=True)


def serve(rate):
    Handler.rate = rate
    server = http.server.ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    server.daemon_threads = True
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(FOLDER / "server.pem", FOLDER / "server.key")
    server.socket = context.wrap_socket(server.socket, server_side=True, do_handshake_on_connect=False)
    print(f"Serving {FOLDER / 'files'} at https://localhost:{PORT}", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=["prepare", "serve"])
    parser.add_argument("--size-mb", type=int, default=100, help="size of the default bundle")
    parser.add_argument("--version", type=int, default=1)
    parser.add_argument("--mbps", type=float, default=0, help="limit each connection's speed")
    args = parser.parse_args()
    prepare(args.size_mb, args.version) if args.command == "prepare" else serve(args.mbps)
