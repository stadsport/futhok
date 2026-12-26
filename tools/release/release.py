#!/usr/bin/env python3
"""Makes the APK that testers get and the App Bundle for Google Play (docs/RELEASES.md).

    tools/release/release.py keygen   # owner only, once: makes the signing key (asks for a password)
    tools/release/release.py build    # runs every check and builds the unsigned APK
    tools/release/release.py sign     # owner only: signs that APK (asks for the key's password)

    tools/release/release.py keygen-upload  # owner only, once: makes the key for uploads to Google Play
    tools/release/release.py bundle         # runs every check and builds the unsigned App Bundle
    tools/release/release.py sign-bundle    # owner only: signs that bundle with the upload key
"""
import argparse
import hashlib
import os
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KEY = Path.home() / ".config/flowtype/release-key.p12"
ALIAS = "futhok"
OUT = ROOT / "releases-local"
CERTIFICATE = Path(__file__).with_name("certificate.sha256")
BUILT = ROOT / "app/build/outputs/apk/full/release/app-full-release-unsigned.apk"
UPLOAD_KEY = Path.home() / ".config/flowtype/upload-key.p12"
UPLOAD_CERTIFICATE = Path(__file__).with_name("upload-certificate.sha256")
BUILT_BUNDLE = ROOT / "app/build/outputs/bundle/fullRelease/app-full-release.aab"
APP_ID = "dev.flowtype.app"


def build_tool(name):
    sdk = re.search(r"^sdk\.dir=(.+)$", (ROOT / "local.properties").read_text(), re.M).group(1)
    versions = sorted((Path(sdk) / "build-tools").iterdir(), key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])
    return versions[-1] / name


def output(*args):
    return subprocess.run([str(a) for a in args], check=True, capture_output=True, text=True).stdout


def facts(badging):
    """The app's ID, version and whether it is a debug build, from `aapt2 dump badging`."""
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    return {"id": package[1], "code": int(package[2]), "name": package[3], "debug": "application-debuggable" in badging}


def refusal(app, released):
    """Why this APK can't go to testers, or None. [released] has the version codes that went out."""
    if app["debug"]:
        return "This is a debug build: its private data can be read over USB."
    if app["id"] != APP_ID:
        return f"This is {app['id']}, not {APP_ID}."
    if released and app["code"] <= max(released):
        return f"Version code {app['code']} isn't above {max(released)}, which went out already. Raise it in app/build.gradle.kts."
    return None


def file_name(app, kind="apk"):
    return f"futhok-{app['name']}-{app['code']}.{kind}"


def released(folder, kind="apk"):
    names = (re.fullmatch(rf"futhok-.+-(\d+)\.{kind}", p.name) for p in Path(folder).glob(f"futhok-*.{kind}"))
    return [int(n[1]) for n in names if n]


def bundle_facts(bundle):
    """[facts] of an App Bundle: aapt2 reads its manifest and resources once they are laid out as an APK."""
    with tempfile.TemporaryDirectory() as folder:
        apk = Path(folder) / "base.apk"
        with zipfile.ZipFile(bundle) as source, zipfile.ZipFile(apk, "w") as target:
            target.writestr("AndroidManifest.xml", source.read("base/manifest/AndroidManifest.xml"))
            target.writestr("resources.pb", source.read("base/resources.pb"))
            for name in source.namelist():
                if name.startswith("base/res/"):
                    target.writestr(name[len("base/"):], source.read(name))
        return facts(output(build_tool("aapt2"), "dump", "badging", apk))


def signer(apk):
    """The SHA-256 of the certificate the APK is signed with; fails if the signature is not valid."""
    return re.search(r"certificate SHA-256 digest: ([0-9a-f]{64})", output(build_tool("apksigner"), "verify", "--print-certs", apk))[1]


def bundle_signer(bundle):
    """The SHA-256 of the certificate the bundle is signed with; fails if the signature is not valid."""
    if "jar verified." not in output("jarsigner", "-J-Duser.language=en", "-verify", bundle):
        sys.exit("The bundle's signature isn't valid.")
    printed = output("keytool", "-J-Duser.language=en", "-printcert", "-jarfile", bundle)
    return re.search(r"SHA256: ([0-9A-F:]{95})", printed)[1].replace(":", "").lower()


def keygen(key, certificate=CERTIFICATE, password=None, name="Futhok", after="testers can't get updates", then="sign"):
    if Path(key).resolve().is_relative_to(ROOT):
        sys.exit("Keep the signing key outside the repository.")
    if key.exists() or certificate.exists():
        sys.exit(f"A key exists already ({key if key.exists() else certificate}). Phones refuse updates signed with "
                 "another key, so this script won't replace it.")
    key.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    if password is None:
        print("Choose a password for the signing key. You need it for every release.")
    # keytool asks for the password on the terminal itself; this script never sees it.
    old = os.umask(0o077)
    try:
        made = subprocess.run(["keytool", "-genkeypair", "-keystore", str(key), "-storetype", "PKCS12", "-alias", ALIAS,
                               "-keyalg", "RSA", "-keysize", "4096", "-validity", "18250", "-dname", f"CN={name}",
                               *(["-storepass", password] if password else [])])
    finally:
        os.umask(old)
    if made.returncode or not key.exists():
        sys.exit("No key was made.")
    print(f"\nSigning key: {key}\n  Back this file up somewhere safe, and keep the password separately. Never commit or share it."
          f"\n  Without both, {after}.\nNext: tools/release/release.py {then}")


def build(built=BUILT, task="assembleFullRelease", read=None, kind="apk", then="sign"):
    changed = output("git", "-C", ROOT, "status", "--porcelain", "--untracked-files=no").strip()
    if changed:
        sys.exit(f"Commit these first, so that the release can be made again:\n{changed}")
    built.unlink(missing_ok=True)
    if subprocess.run([ROOT / "gradlew", "-q", "--parallel", "check", f":app:{task}"], cwd=ROOT).returncode:
        sys.exit("The checks or the build failed, so there is nothing to sign.")
    app = read(built) if read else facts(output(build_tool("aapt2"), "dump", "badging", built))
    problem = refusal(app, released(OUT, kind))
    if problem:
        sys.exit(problem)
    print(f"Ready to sign: Futhok {app['name']} ({app['code']}). Next, the owner: tools/release/release.py {then}")


def sign(key, unsigned=BUILT, folder=OUT, certificate=CERTIFICATE, password=None):
    if not key.exists():
        sys.exit(f"No signing key at {key}. Make one first: tools/release/release.py keygen")
    if not unsigned.exists():
        sys.exit("Nothing to sign. First: tools/release/release.py build")
    app = facts(output(build_tool("aapt2"), "dump", "badging", unsigned))
    problem = refusal(app, released(folder))
    if problem:
        sys.exit(problem)
    folder.mkdir(exist_ok=True)
    done, temporary = folder / file_name(app), folder / "signing.tmp"
    print(f"Futhok {app['name']} ({app['code']})")
    try:
        # apksigner asks for the password on the terminal itself.
        if subprocess.run([str(build_tool("apksigner")), "sign", "--ks", str(key), "--ks-key-alias", ALIAS,
                           "--v4-signing-enabled", "false", *(["--ks-pass", f"pass:{password}"] if password else []),
                           "--out", str(temporary), str(unsigned)]).returncode:
            sys.exit("Not signed.")
        by = signer(temporary)
        if certificate.exists() and certificate.read_text().strip() != by:
            sys.exit("This is not the key that earlier releases were signed with, so nothing was kept.")
        certificate.write_text(by + "\n")
        temporary.rename(done)
    finally:
        temporary.unlink(missing_ok=True)
    print(f"\nFor testers: {done}\nSHA-256: {hashlib.sha256(done.read_bytes()).hexdigest()}")
    return done


def sign_bundle(key, unsigned=BUILT_BUNDLE, folder=OUT, certificate=UPLOAD_CERTIFICATE, password=None):
    if not key.exists():
        sys.exit(f"No upload key at {key}. Make one first: tools/release/release.py keygen-upload")
    if not unsigned.exists():
        sys.exit("Nothing to sign. First: tools/release/release.py bundle")
    app = bundle_facts(unsigned)
    problem = refusal(app, released(folder, "aab"))
    if problem:
        sys.exit(problem)
    folder.mkdir(exist_ok=True)
    done, temporary = folder / file_name(app, "aab"), folder / "signing-bundle.tmp"
    print(f"Futhok {app['name']} ({app['code']}) for Google Play")
    try:
        # jarsigner asks for the password on the terminal itself.
        if subprocess.run(["jarsigner", "-keystore", str(key), "-sigalg", "SHA256withRSA", "-digestalg", "SHA-256",
                           *(["-storepass", password] if password else []),
                           "-signedjar", str(temporary), str(unsigned), ALIAS]).returncode:
            sys.exit("Not signed.")
        by = bundle_signer(temporary)
        if certificate.exists() and certificate.read_text().strip() != by:
            sys.exit("This is not the key that earlier uploads were signed with, so nothing was kept.")
        certificate.write_text(by + "\n")
        temporary.rename(done)
    finally:
        temporary.unlink(missing_ok=True)
    print(f"\nFor Google Play: {done}\nSHA-256: {hashlib.sha256(done.read_bytes()).hexdigest()}")
    return done


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=["keygen", "build", "sign", "keygen-upload", "bundle", "sign-bundle"])
    parser.add_argument("--key", type=Path)
    options = parser.parse_args()
    if options.command == "keygen":
        keygen(options.key or KEY)
    elif options.command == "build":
        build()
    elif options.command == "sign":
        sign(options.key or KEY)
    elif options.command == "keygen-upload":
        keygen(options.key or UPLOAD_KEY, UPLOAD_CERTIFICATE, name="Futhok upload",
               after="you have to ask Google to reset the upload key", then="sign-bundle")
    elif options.command == "bundle":
        build(BUILT_BUNDLE, "bundleFullRelease", bundle_facts, "aab", "sign-bundle")
    else:
        sign_bundle(options.key or UPLOAD_KEY)


if __name__ == "__main__":
    main()
