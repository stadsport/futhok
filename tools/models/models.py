#!/usr/bin/env python3
"""The signed list of model files FlowType downloads (docs/MODELS.md).

    tools/models/models.py build     # write manifest.json from catalog.json and the pinned files
    tools/models/models.py links     # ask each server for the files' sizes and hashes (no downloads)
    tools/models/models.py keygen    # owner only, once: make the signing key, outside the repository
    tools/models/models.py sign      # owner only: sign manifest.json (asks for the key's passphrase)
    tools/models/models.py verify    # check the signature with the public key FlowType ships
"""
import argparse
import base64
import json
import os
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / "tools/models/catalog.json"
PINS = ROOT / "tools/bench/models.json"
ASSETS = ROOT / "models/src/main/assets/models"
KEY = Path(os.environ.get("FLOWTYPE_MODELS_KEY", "~/.config/flowtype/models-signing-key.pem")).expanduser()


def build(catalog, pins):
    """The manifest as text: the catalog, with each file's address, size and hash from the pins."""
    files, names = {}, {}
    for file_id, (repo, name) in catalog["files"].items():
        pin = pins[repo]["files"][name]
        names[file_id] = name
        files[file_id] = {
            "url": f"https://huggingface.co/{repo}/resolve/{pins[repo]['revision']}/{name}",
            "size": pin["size"], "sha256": pin["sha256"],
        }
    models = {}
    for model_id, model in catalog["models"].items():
        by_name = {names[f]: f for f in model["files"]}
        if len(by_name) != len(model["files"]):
            raise ValueError(f"{model_id}: two files have the same name")
        models[model_id] = {**model, "files": by_name}
    used = {f for m in catalog["models"].values() for f in m["files"]}
    if used != set(files):
        raise ValueError(f"files no model uses: {sorted(set(files) - used)}")
    manifest = {"format": 1, "version": catalog["version"], "minAppVersion": catalog["minAppVersion"],
                "files": files, "models": models, "bundles": catalog["bundles"]}
    if "languages" in catalog:
        manifest["languages"] = catalog["languages"]
    return json.dumps(manifest, indent=1) + "\n"


def built():
    return build(json.loads(CATALOG.read_text()), json.loads(PINS.read_text()))


def openssl(*args, **kwargs):
    # openssl asks for a passphrase on the terminal itself; this script never sees it.
    return subprocess.run(["openssl", *map(str, args)], **kwargs)


def inside(path, folder):
    return Path(path).resolve().is_relative_to(Path(folder).resolve())


def keygen(key, assets, encrypt=True):
    public = assets / "manifest-key.pem"
    if inside(key, ROOT):
        sys.exit("Keep the private key outside the repository.")
    if key.exists() or public.exists():
        sys.exit(f"A key exists already ({key if key.exists() else public}). A new one would stop installed apps "
                 "from accepting new manifests, so this script won't replace it.")
    key.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    temporary = key.with_name(key.name + ".new")
    temporary.unlink(missing_ok=True)
    os.close(os.open(temporary, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600))
    try:
        if encrypt:
            print("Choose a passphrase for the signing key. You need it each time you sign.")
        if openssl("genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256",
                   *(["-aes-256-cbc"] if encrypt else []), "-out", temporary).returncode:
            sys.exit("No key was made.")
        if encrypt:
            print("Once more, to write the public half:")
        half = openssl("pkey", "-in", temporary, "-pubout", stdout=subprocess.PIPE)
        if half.returncode:
            sys.exit("Wrong passphrase, so no key was made. Run this again.")
        os.chmod(temporary, 0o600)
        temporary.rename(key)
    finally:
        temporary.unlink(missing_ok=True)
    assets.mkdir(parents=True, exist_ok=True)
    public.write_bytes(half.stdout)
    print(f"\nPrivate key: {key}\n  Back this file up somewhere safe, and keep the passphrase separately. Never commit or share it."
          f"\nPublic key:  {public}\n  This half goes in the app.\nNext: tools/models/models.py sign")


def verify(assets):
    with tempfile.TemporaryDirectory() as folder:
        der = Path(folder) / "sig"
        der.write_bytes(base64.b64decode((assets / "manifest.json.sig").read_bytes()))
        return openssl("dgst", "-sha256", "-verify", assets / "manifest-key.pem", "-signature", der,
                       assets / "manifest.json", stdout=subprocess.DEVNULL).returncode == 0


def sign(key, assets):
    manifest, signature = assets / "manifest.json", assets / "manifest.json.sig"
    if not key.exists():
        sys.exit(f"No signing key at {key}. Make one first: tools/models/models.py keygen")
    print(summary(json.loads(manifest.read_text())))
    print("\nEnter the key's passphrase to sign this list.")
    result = openssl("dgst", "-sha256", "-sign", key, manifest, stdout=subprocess.PIPE)
    if result.returncode:
        sys.exit("Not signed.")
    previous = signature.read_bytes() if signature.exists() else None
    signature.write_bytes(base64.encodebytes(result.stdout))
    if not verify(assets):
        if previous is None:
            signature.unlink()
        else:
            signature.write_bytes(previous)
        sys.exit("This key does not match the public key FlowType ships, so nothing was signed.")
    print(f"Signed: {signature}")


def summary(manifest):
    lines = [f"Model list version {manifest['version']}"]
    for name, bundle in manifest["bundles"].items():
        for kind in ("models", "fallbacks"):
            for model_id in bundle[kind]:
                model = manifest["models"][model_id]
                size = sum(manifest["files"][f]["size"] for f in model["files"].values())
                lines.append(f"  {name} {kind[:-1]}: {model['name']}, {size / 1e9:.2f} GB, {model['licence']}")
    for tag, language in manifest.get("languages", {}).items():
        model = manifest["models"][language["model"]]
        size = sum(manifest["files"][f]["size"] for f in model["files"].values())
        lines.append(f"  optional language {tag}: {model['name']}, {size / 1e9:.2f} GB, {model['licence']}")
    return "\n".join(lines)


def links(manifest):
    """Compares what each server says about a file, without downloading it."""
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *args):
            return None

    ok = True
    for file_id, file in manifest["files"].items():
        request = urllib.request.Request(file["url"], method="HEAD", headers={"User-Agent": "model-links"})
        try:
            headers = urllib.request.build_opener(NoRedirect).open(request, timeout=20).headers
        except urllib.error.HTTPError as error:
            headers = error.headers if error.code in (301, 302, 303, 307, 308) else None
            if headers is None:
                print(f"FAIL {file_id}: HTTP {error.code}")
                ok = False
                continue
        size = headers.get("X-Linked-Size") or headers.get("Content-Length")
        tag = (headers.get("X-Linked-ETag") or headers.get("ETag") or "").strip('W/"')
        good = size == str(file["size"]) and (len(tag) != 64 or tag == file["sha256"])
        ok &= good
        print(f"{'ok  ' if good else 'FAIL'} {file_id}: size {size}, {'hash matches' if tag == file['sha256'] else 'no SHA-256 from the server' if len(tag) != 64 else 'hash differs'}")
    return ok


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=["build", "links", "keygen", "sign", "verify"])
    command = parser.parse_args().command
    if command == "build":
        ASSETS.mkdir(parents=True, exist_ok=True)
        (ASSETS / "manifest.json").write_text(built())
        print(summary(json.loads(built())))
    elif command == "links":
        sys.exit(0 if links(json.loads(built())) else 1)
    elif command == "keygen":
        keygen(KEY, ASSETS)
    elif command == "sign":
        if (ASSETS / "manifest.json").read_text() != built():
            sys.exit("manifest.json is out of date. Run: tools/models/models.py build")
        sign(KEY, ASSETS)
    elif command == "verify":
        good = verify(ASSETS)
        print("The signature is good." if good else "The signature does NOT match.")
        sys.exit(0 if good else 1)


if __name__ == "__main__":
    main()
