"""Packs Command Deck for release: release/CommandDeck.zip, with a CommandDeck/ folder at its root.

The archive filename has no version because commanddeck.version points to
releases/latest/download/CommandDeck.zip, so every release uploads an asset of that exact name.

    python release.py

Included: mod_info.json, commanddeck.version, icon.ico, LICENSE, README.md, CHANGELOG.md, data/, graphics/, jars/, src/.
Excluded: build/, docs/, native-smoke/, .github/, .idea/, build.ps1, release.py, .gitignore.

Stops if a source file is newer than jars/CommandDeck.jar (rebuild with build.ps1 first) or if
mod_info.json and commanddeck.version disagree.
"""
import json
import os
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
MOD_FOLDER = "CommandDeck"
FILES = ["mod_info.json", "commanddeck.version", "icon.ico", "LICENSE", "README.md", "CHANGELOG.md"]
FOLDERS = ["data", "graphics", "jars", "src"]
SKIP_DIRS = {"__pycache__", ".idea"}
SKIP_SUFFIXES = (".tmp", ".pyc", ".iml")
JAR = os.path.join(ROOT, "jars", "CommandDeck.jar")


def fail(msg):
    print("RELEASE_FAILED: " + msg, file=sys.stderr)
    sys.exit(1)


def load_json(path):
    with open(path, encoding="utf-8") as f:
        text = "\n".join(line for line in f.read().splitlines() if not line.lstrip().startswith("#"))
    return json.loads(text)


def check_versions():
    mod_ver = load_json(os.path.join(ROOT, "mod_info.json"))["version"]
    mv = load_json(os.path.join(ROOT, "commanddeck.version"))["modVersion"]
    vfile_ver = f"{mv['major']}.{mv['minor']}.{mv['patch']}"
    if mod_ver != vfile_ver:
        fail(f"mod_info.json version ({mod_ver}) != commanddeck.version ({vfile_ver})")
    return mod_ver


def walk(folder):
    for dirpath, dirnames, filenames in os.walk(os.path.join(ROOT, folder)):
        dirnames[:] = sorted(d for d in dirnames if d not in SKIP_DIRS)
        for name in sorted(filenames):
            if not name.endswith(SKIP_SUFFIXES):
                yield os.path.join(dirpath, name)


def check_jar_fresh(ci=False):
    if not os.path.isfile(JAR):
        fail("jars/CommandDeck.jar is missing: build it with build.ps1")
    if ci:
        jar_commit = subprocess.check_output(
            ["git", "log", "-1", "--format=%H", "--", "jars/CommandDeck.jar"], cwd=ROOT, text=True
        ).strip()
        src_commit = subprocess.check_output(
            ["git", "log", "-1", "--format=%H", "--", "src"], cwd=ROOT, text=True
        ).strip()
        if not jar_commit:
            fail("jars/CommandDeck.jar has no git history")
        if src_commit and subprocess.call(
            ["git", "merge-base", "--is-ancestor", src_commit, jar_commit], cwd=ROOT
        ) != 0:
            fail(
                "src/ was changed in a newer commit (%s) than jars/CommandDeck.jar (%s): rebuild the jar"
                % (src_commit[:7], jar_commit[:7])
            )
        return
    built = os.path.getmtime(JAR)
    newer = [p for p in walk("src") if p.endswith((".kt", ".java")) and os.path.getmtime(p) > built]
    if newer:
        fail(
            "%d source file(s) changed after jars/CommandDeck.jar was built, e.g. %s: rebuild with build.ps1"
            % (len(newer), os.path.relpath(newer[0], ROOT))
        )


def main():
    ci = "--ci" in sys.argv[1:]
    ver = check_versions()
    check_jar_fresh(ci=ci)

    entries = [os.path.join(ROOT, f) for f in FILES]
    for f in entries:
        if not os.path.isfile(f):
            fail("missing " + os.path.relpath(f, ROOT))
    for folder in FOLDERS:
        entries.extend(walk(folder))

    out_dir = os.path.join(ROOT, "release")
    os.makedirs(out_dir, exist_ok=True)
    out = os.path.join(out_dir, MOD_FOLDER + ".zip")
    tmp = out + ".tmp"
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        for path in entries:
            name = MOD_FOLDER + "/" + os.path.relpath(path, ROOT).replace(os.sep, "/")
            z.write(path, name)
    os.replace(tmp, out)
    print("%s (%s): %d files (%d KB)" % (out, ver, len(entries), os.path.getsize(out) // 1024))


if __name__ == "__main__":
    main()
