"""Install one existing Android debug identity per user. Never print private material."""
import argparse
import base64
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile

HOME = Path.home()
TARGET = HOME / ".headlines" / "debug.keystore"


def fingerprint(path):
    if not path.is_file():
        raise SystemExit(f"Missing debug keystore: {path}")
    listing = subprocess.check_output(["keytool", "-J-Duser.language=en", "-list",
                                       "-keystore", str(path), "-storepass", "android"])
    if b"Your keystore contains 1 entry" not in listing:
        raise SystemExit("Use a dedicated debug keystore containing just the Android debug key.")
    command = ["keytool", "-storepass", "android", "-keystore", str(path),
               "-alias", "androiddebugkey"]
    # A certificate-only entry cannot sign APKs. Test possession of the key.
    subprocess.run(command + ["-certreq", "-keypass", "android"], check=True,
                   stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL)
    cert = subprocess.check_output(command + ["-exportcert"], stdin=subprocess.DEVNULL)
    return hashlib.sha256(cert).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--from", dest="source", type=Path, help="existing standard debug keystore")
    parser.add_argument("--github", action="store_true", help="replace the NotToxel/Headlines Actions debug secret")
    args = parser.parse_args()
    legacy = Path(__file__).resolve().parents[1] / "build" / "debug.keystore"
    source = args.source or (TARGET if TARGET.exists() else legacy if legacy.exists()
                             else HOME / ".android" / "debug.keystore")
    if os.environ.get("HEADLINES_DEBUG_KEYSTORE"):
        raise SystemExit("Unset HEADLINES_DEBUG_KEYSTORE before installing a shared identity.")
    digest = fingerprint(source)
    print("Debug certificate SHA-256:", digest)
    if TARGET.exists():
        if fingerprint(TARGET) != digest:
            raise SystemExit("Different key already configured. Back it up and move it before switching.")
    else:
        TARGET.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=TARGET.parent) as temporary:
            copy = Path(temporary) / "key"
            copy.write_bytes(source.read_bytes())
            copy.chmod(0o600)
            if fingerprint(copy) != digest:
                raise SystemExit("Key changed during import")
            os.link(copy, TARGET)
    print("Configured:", TARGET)
    if args.github:
        repo = "NotToxel/Headlines"
        if input(f"Replace the Actions debug key for {repo}? Type {repo} to continue: ") != repo:
            raise SystemExit("GitHub unchanged")
        subprocess.run(["gh", "secret", "set", "HEADLINES_DEBUG_KEYSTORE_BASE64", "--repo", repo],
                       input=base64.b64encode(TARGET.read_bytes()), check=True)
        subprocess.run(["gh", "variable", "set", "HEADLINES_DEBUG_CERT_SHA256", "--repo", repo,
                        "--body", digest], check=True)


if __name__ == "__main__":
    main()
