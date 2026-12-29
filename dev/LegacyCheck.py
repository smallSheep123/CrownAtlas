"""Check selected rules at a pinned BlockCrown revision, outside the game.

Run from CrownAtlas. Pass a trusted local Git clone and Gson 2.10.1. The
checkout is not changed. This compiles and runs Java, so review the source
and your local toolchain first. Only the pinned public revision is supported.
"""
import argparse
import io
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile


REVISION = "d32a0c2279ed169f7eb69f9b45a9350d58f10554"
SIM = "java/cn/blockcrown/sim"
SOURCE = f"BlockCrown/src/main/{SIM}"
TEST = f"BlockCrown/src/test/{SIM}"
MANUSCRIPTS = ("BlockCrown/design/claude", "BlockCrown/design/agy")
SUITES = (
    "BowShot", "FieldCourage", "Fencing", "Windlass", "Visage",
    "PersonalService", "Roster", "Provisions", "LocalTrade", "Siege",
    "FamilyPlanning", "NavalHands",
)


def extract_inputs(repository, dest):
    archive = subprocess.check_output([
        "git", "--no-replace-objects", "-C", str(repository),
        "archive", "--format=zip", REVISION, "--", SOURCE, TEST, *MANUSCRIPTS,
    ])
    java = []
    with zipfile.ZipFile(io.BytesIO(archive)) as z:
        for entry in z.infolist():
            if entry.is_dir():
                continue
            p = Path(entry.filename)
            if p.suffix == ".java" and p.parent.as_posix() in (SOURCE, TEST):
                java.append(p.as_posix())
            elif any(folder in p.parents for folder in map(Path, MANUSCRIPTS)):
                p = p.relative_to("BlockCrown")
            else:
                continue
            target = (dest / p).resolve()
            if dest not in target.parents:
                raise ValueError("Unexpected archive path")
            target.parent.mkdir(exist_ok=True, parents=True)
            target.write_bytes(z.read(entry))
    if not java:
        raise ValueError("No legacy Java sources found")
    return sorted(java)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True,
                        help="local clone root containing the BlockCrown folder")
    parser.add_argument("--gson", type=Path, required=True,
                        help="local gson-2.10.1.jar used by old save checks")
    args = parser.parse_args()
    jar = args.gson.resolve()
    if not jar.is_file() or jar.name != "gson-2.10.1.jar":
        parser.error("Use a local gson-2.10.1.jar")
    build = Path(__file__).resolve().parents[1] / ".localbuild"
    build.mkdir(exist_ok=True)
    if build.resolve() != build:
        parser.error("Use a local .localbuild directory")
    print("Checking BlockCrown", REVISION, flush=True)
    with tempfile.TemporaryDirectory(prefix="legacy-test-", dir=build) as tmp:
        work = Path(tmp).resolve()
        java = extract_inputs(args.repo.resolve(strict=True), work)
        (work / "classes").mkdir()
        args_file = "".join(f'"{name}"\n' for name in java)
        (work / "sources.txt").write_text(args_file, encoding="utf-8")
        subprocess.run([
            "javac", "--release", "17", "-encoding", "UTF-8", "-proc:none",
            "-classpath", "classes", "-d", "classes", "@sources.txt",
        ], cwd=work, check=True)
        for suite in SUITES:
            label = suite + "Checks"
            run = subprocess.run([
                "java", "-ea", "-Xmx384m", "-Dfile.encoding=UTF-8", "-cp",
                "classes" + os.pathsep + str(jar), "cn.blockcrown.sim." + label,
            ], cwd=work, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                encoding="utf-8", errors="replace", timeout=120)
            if run.returncode or "Gson unavailable" in run.stdout:
                print(run.stdout)
                raise SystemExit(label + " failed or skipped save tests")
            print(label, "OK", flush=True)
    print(len(SUITES), "historical suites passed. No CrownAtlas game code tested.")


if __name__ == "__main__":
    main()
