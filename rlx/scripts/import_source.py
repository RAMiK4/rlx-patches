#!/usr/bin/env python3
"""Imports or syncs a patches source into RLX, keeping its history and authors.

    rlx/scripts/import_source.py <name> [--ref TAG_OR_BRANCH] [--no-merge] [--trailer TRAILER]

The sources are listed in rlx/sources.lock. For a source, the script

1. clones its repository and checks out the ref (the lock's ref, or --ref),
2. keeps only the paths of rlx/sources/<name>/paths.txt and moves them where RLX builds them,
   with git filter-repo, and applies the text rules of its replace file (renames that keep
   the source out of the names Morphe and RLX use, see rlx/README.md),
3. fetches the rewritten history into refs/rlx-sources/<name> and merges it into the current
   branch (the first import merges unrelated histories),
4. writes the commit, version and the Morphe patcher and library versions of the source into
   the lock, and the changelog of an app source into rlx/sources/<name>/CHANGELOG.md (for the
   release notes), in the merge commit.

git filter-repo gives the same commits for the same upstream history and the same rules, so a
sync merges only the new upstream commits. Changing paths.txt or the replace file rewrites the
whole imported history: do it only when it is needed, and say so in the commit.

Adding a source (another app, or one app from another patches bundle): an entry in
rlx/sources.lock, a paths.txt, and a Gradle project for its patches in apps/ (rlx/settings.gradle.kts).
"""

import argparse
import json
import re
import shutil
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOCK = ROOT / "rlx" / "sources.lock"


def run(*args, cwd=None, capture=False):
    result = subprocess.run(args, cwd=cwd, check=True, text=True,
                            stdout=subprocess.PIPE if capture else None)
    return result.stdout.strip() if capture else None


def git(*args, cwd=ROOT, capture=False):
    return run("git", *args, cwd=cwd, capture=capture)


def read_lock():
    return json.loads(LOCK.read_text(encoding="utf-8"))


def write_lock(lock):
    LOCK.write_text(json.dumps(lock, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def find_version(text, patterns):
    for pattern in patterns:
        match = re.search(pattern, text, re.MULTILINE)
        if match:
            return match.group(1)
    return None


def upstream_versions(checkout):
    """The version of the source and the Morphe patcher and library versions it builds with."""

    def read(path):
        file = checkout / path
        return file.read_text(encoding="utf-8") if file.exists() else ""

    catalog = read("gradle/libs.versions.toml")
    build = read("build.gradle.kts") + read("patches/build.gradle.kts")
    properties = read("gradle.properties")
    return {
        "version": find_version(properties, [r"^version\s*=\s*(\S+)"])
        or find_version(build, [r'getOrElse\("([0-9][^"]*)"\)']),
        "morphePatcher": find_version(catalog, [r'^morphe-patcher\s*=\s*"([^"]+)"'])
        or find_version(build, [r'"app\.morphe:morphe-patcher:([^"]+)"']),
        "morphePatchesLibrary": find_version(catalog, [r'^morphe-patches-library\s*=\s*"([^"]+)"'])
        or find_version(build, [r'"app\.morphe:morphe-patches-library:([^"]+)"']),
    }


def selection_rules(paths_file):
    """The rename rules of paths.txt without their targets: the paths to keep, matched before renaming."""
    rules = []
    for line in paths_file.read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            rules.append(line.split("==>", 1)[0])
    return "\n".join(rules) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("name", help="the source, as named in rlx/sources.lock")
    parser.add_argument("--ref", help="tag or branch to import (default: the ref of the lock)")
    parser.add_argument("--no-merge", action="store_true",
                        help="only rewrite and fetch into refs/rlx-sources/<name>")
    parser.add_argument("--trailer", action="append", default=[],
                        help="trailer for the merge commit, such as Co-Authored-By: ... (repeatable)")
    args = parser.parse_args()

    if shutil.which("git-filter-repo") is None:
        sys.exit("git filter-repo is required: pip install git-filter-repo")
    if git("status", "--porcelain", "--untracked-files=no", capture=True):
        sys.exit("The working tree has changes: commit or stash them first")

    lock = read_lock()
    source = lock["sources"].get(args.name) or sys.exit(f"{args.name} is not in {LOCK}")
    ref = args.ref or source["ref"]
    rules_dir = ROOT / "rlx" / "sources" / args.name
    paths_file = rules_dir / "paths.txt"
    replace_file = ROOT / source["replaceText"] if source.get("replaceText") else None

    with tempfile.TemporaryDirectory(prefix=f"rlx-{args.name}-") as temp:
        checkout = Path(temp) / "repo"
        print(f"Cloning {source['repository']} ({ref})")
        run("git", "-c", "advice.detachedHead=false", "clone", "--quiet", "--branch", ref,
            source["repository"], str(checkout))
        commit = git("rev-parse", "HEAD", cwd=checkout, capture=True)
        versions = upstream_versions(checkout)
        # The changelog of an app, for its new features in the release notes (rlx/scripts/release_notes.py).
        changelog = checkout / "CHANGELOG.md"
        changelog = changelog.read_text(encoding="utf-8") if source.get("kind") == "app" and changelog.exists() else None
        git("checkout", "--quiet", "-B", "rlx-import", cwd=checkout)

        selection = Path(temp) / "selection.txt"
        selection.write_text(selection_rules(paths_file), encoding="utf-8")
        filter_repo = ["git", "filter-repo", "--force", "--quiet", "--refs", "rlx-import"]
        run(*filter_repo, "--paths-from-file", str(selection), cwd=checkout)
        rename = [*filter_repo, "--paths-from-file", str(paths_file)]
        if replace_file:
            rename += ["--replace-text", str(replace_file)]
        run(*rename, cwd=checkout)

        imported = git("rev-parse", "rlx-import", cwd=checkout, capture=True)
        target = f"refs/rlx-sources/{args.name}"
        git("fetch", "--quiet", "--no-tags", str(checkout), f"+rlx-import:{target}")

    print(f"{args.name} {versions['version']} ({commit[:12]}) rewritten to {imported[:12]}, fetched into {target}")
    if args.no_merge:
        return

    first_import = subprocess.run(["git", "merge-base", "HEAD", target], cwd=ROOT,
                                  stdout=subprocess.DEVNULL).returncode != 0
    merge = ["merge", "--no-ff", "--no-commit", "--quiet"]
    if first_import:
        merge.append("--allow-unrelated-histories")
    if subprocess.run(["git", *merge, target], cwd=ROOT).returncode != 0:
        sys.exit("The merge has conflicts: resolve them, then run the script again with --ref "
                 f"{ref} to record the source in the lock, or update the lock by hand")

    source.update({
        "ref": ref,
        "commit": commit,
        "version": versions["version"],
        "morphePatcher": versions["morphePatcher"],
        "morphePatchesLibrary": versions["morphePatchesLibrary"],
        "imported": imported,
        "importedAt": datetime.now(timezone.utc).strftime("%Y-%m-%d"),
    })
    write_lock(lock)
    git("add", str(LOCK))
    if changelog is not None:
        (rules_dir / "CHANGELOG.md").write_text(changelog, encoding="utf-8")
        git("add", str(rules_dir / "CHANGELOG.md"))
    action = "Import" if first_import else "Sync"
    trailers = [f"--trailer={trailer}" for trailer in args.trailer]
    git("commit", "--quiet", *trailers, "-m",
        f"{action} {args.name} {versions['version']} ({source['repository']} {commit[:12]})")
    print(f"Merged into {git('rev-parse', '--abbrev-ref', 'HEAD', capture=True)}")


if __name__ == "__main__":
    main()
