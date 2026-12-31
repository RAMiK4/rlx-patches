#!/usr/bin/env python3
"""Checks that the extension code in a patched app finds the methods and fields it uses.

Extensions are built on their own and merged into the app when it is patched. If two of them bring the same class
in different versions, one wins, and a method that only the other has is missing: the app is patched without an
error and crashes with NoSuchMethodError when the code runs. This looks up every reference from extension code to
extension code in the DEX files of the patched app.

Usage: check_extensions.py <patched.apk> <dexdump>   (dexdump: Android SDK build tools)
Prints one line for each missing class, method or field and exits with 1 if there is any.
"""

import collections
import concurrent.futures
import os
import re
import subprocess
import sys
import tempfile
import zipfile

EXTENSION = re.compile(r"L(app/morphe/extension|app/rlx/extension|app/crimera)/")
MARKERS = (b"Lapp/morphe/extension/", b"Lapp/rlx/extension/")
REFERENCE = re.compile(r"(?:invoke-|[si]get|[si]put)\S* .*?(L[^;]+;)\.(\S+) // (method|field)@")
QUOTED = re.compile(r"'(.*)'")
# Methods of java.lang.Object, which any class and interface has.
OBJECT_METHODS = {"getClass", "equals", "hashCode", "toString", "clone", "wait", "notify", "notifyAll", "finalize"}


class Dex:
    def __init__(self):
        self.parents = {}
        self.members = collections.defaultdict(set)
        self.references = collections.defaultdict(set)


def read(dexdump, path):
    """Reads the extension classes of a DEX file: their parents, members and references."""
    dex = Dex()
    owner = section = name = method = None
    with subprocess.Popen(
        [dexdump, "-d", path], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, errors="replace"
    ) as process:
        for line in process.stdout:
            if line.startswith("  Class descriptor"):
                owner = QUOTED.search(line)[1]
                section = None
                if not EXTENSION.match(owner):
                    owner = None
                else:
                    dex.parents[owner] = []
            elif owner is None:
                continue
            elif line.startswith("  Superclass"):
                dex.parents[owner].append(QUOTED.search(line)[1])
            elif line.startswith("  Interfaces"):
                section = "interfaces"
            elif section == "interfaces" and line.startswith("    #"):
                dex.parents[owner].append(QUOTED.search(line)[1])
            elif line.startswith(("  Static fields", "  Instance fields")):
                section = "field"
            elif line.startswith(("  Direct methods", "  Virtual methods")):
                section = "method"
            elif line.startswith("      name          :"):
                name = QUOTED.search(line)[1]
            elif line.startswith("      type          :"):
                dex.members[owner].add((section, f"{name}:{QUOTED.search(line)[1]}"))
                method = name
            elif "|" in line:
                reference = REFERENCE.search(line)
                if reference and EXTENSION.match(reference[1]):
                    dex.references[reference[3], reference[1], reference[2]].add(f"{owner}->{method}")
    if process.returncode:
        raise SystemExit(f"dexdump failed on {path}")
    return dex


def check(apk, dexdump):
    """Returns the number of references checked and the lines of the missing ones."""
    with tempfile.TemporaryDirectory() as folder:
        paths = []
        with zipfile.ZipFile(apk) as archive:
            for entry in archive.namelist():
                if re.fullmatch(r"classes\d*\.dex", entry):
                    data = archive.read(entry)
                    if any(marker in data for marker in MARKERS):
                        paths.append(os.path.join(folder, entry))
                        with open(paths[-1], "wb") as file:
                            file.write(data)
        if not paths:
            raise SystemExit(f"No extension code in {apk}")
        with concurrent.futures.ThreadPoolExecutor(os.cpu_count()) as pool:
            files = list(pool.map(lambda path: read(dexdump, path), paths))

    parents, members, references = {}, collections.defaultdict(set), collections.defaultdict(set)
    for dex in files:
        parents.update(dex.parents)
        for owner, values in dex.members.items():
            members[owner] |= values
        for key, users in dex.references.items():
            references[key] |= users

    def exists(owner, member):
        if owner not in parents:
            # A class of Android or of the app: its members are not looked up.
            return owner != "Ljava/lang/Object;" or member[1].split(":")[0] in OBJECT_METHODS
        return member in members[owner] or any(exists(parent, member) for parent in parents[owner])

    missing = []
    for (kind, owner, member), users in sorted(references.items()):
        if owner not in parents:
            missing.append(f"class {owner} (used by {min(users)})")
        elif member.split(":")[0] not in OBJECT_METHODS and not exists(owner, (kind, member)):
            missing.append(f"{kind} {owner}.{member} (used by {min(users)})")
    return len(references), missing


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    count, missing = check(sys.argv[1], sys.argv[2])
    for line in missing:
        print(f"Missing {line}")
    print(f"{count} references of extension code, {len(missing)} missing")
    sys.exit(1 if missing else 0)


if __name__ == "__main__":
    main()
