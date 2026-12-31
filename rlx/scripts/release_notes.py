#!/usr/bin/env python3
"""
Release notes of an RLX Patches release, written to stdout. Run from the root of the repository, on the
commit that is released (with its patches-list.json).

Environment: VERSION (RLX version), MORPHE (the Morphe base version), PREVIOUS_TAG (the last RLX release,
empty for the first one; an earlier release lists the new features since that one), PIKO_SINCE (optional:
a Piko version such as 3.12.0, lists the Instagram and X features, of Piko and of RLX, since that one instead of
the Piko version of the last RLX release), EXTRA_NOTES (optional Markdown, after the new features), COLLAPSE ("true" collapses
the last three sections on GitHub).

With --manager: the notes for Morphe Manager (the "description" of patches-bundle.json): the sections as
"###", without a version line (the Manager shows the version), without the install section (the source
is already added there) and without collapsed sections (the Manager shows Markdown, not HTML).

With --app Instagram or --app X: only the list of the new features of that app, for the release page of its mod
(RAMiK4/insta-piko, RAMiK4/x-piko). PREVIOUS_TAG is then the RLX release of the last release of the mod; MORPHE is
not needed.

Layout (see rlx/README.md, "Release notes"):

    Based on **Morphe Patches X.Y.Z** and **Piko A.B.C**
    ## ✨ New features         YouTube and YouTube Music: the Morphe features since the base of the last RLX
                              release, so also of the Morphe versions RLX did not release. Instagram and X:
                              the Piko features since the Piko version of the last RLX release (the first
                              release with Piko: since the Piko release before its last stable one).
                              With both: RLX's own new features since the last RLX release (rlx/features.md).
                              The changes of one patch in one line.
                              Last, "✓ All other improvements" alone, as a label like the app lists:
                              fixes are not listed, neither Morphe's nor RLX's.
    ## 🌟 RLX extras          what RLX adds to Morphe Patches (rlx/extras.md), in every release
    ## 📥 Install
    ## 📱 Supported versions   from patches-list.json: the recommended version up to the newest one
    With COLLAPSE=true the last three are collapsed on GitHub (<details>), so the release fits on the page
    without "Show more"; the About page of RLX 2.7.5 and later shows them as headings
    (RlxAboutPage.markdownToHtml).
"""
import json
import os
import re
import subprocess
import sys

ROOT = os.getcwd()

# Morphe entries that are not features of RLX: RLX has its own About page, without Morphe's credits page.
MORPHE_SKIP = ("Settings - Credits",)
# RLX's own new features, by RLX release.
RLX_FEATURES = os.path.join("rlx", "features.md")
# Piko's changelog, copied with each Piko sync (rlx/scripts/import_source.py).
PIKO_CHANGELOG = os.path.join("rlx", "sources", "piko", "CHANGELOG.md")
# The apps of Piko that RLX imports, as Piko's changelog names them, and as RLX names them.
PIKO_APPS = {"Instagram": "Instagram", "Twitter": "X", "NewX": "X"}
# Piko entries that are not features of RLX: the old X app (not imported), app versions (listed under
# "Supported versions"), changes of Piko's own build, and the JSON files of the bookmark folders, which the same
# Piko version replaced with database files (listed in RLX_FEATURES).
PIKO_SKIP = re.compile(
    r"(?i)\bold (x|patches)\b|support for|compatibility list|crimera library|bookmark folders as JSON files")

# First words that are names: they keep their capital letter inside a line ("...; Morphe Search hint").
NAMES = {"Android", "Apple", "Canvas", "Discord", "Gemini", "Ghost", "Google", "Instagram", "Morphe",
         "Premium", "Reels", "Shorts", "Spotify", "Yandex"}


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True, cwd=ROOT).stdout


def key(v):
    # 2.4.0-dev.5 < 2.4.0; app versions such as 21.46.522 have no pre-release part.
    main, _, pre = v.partition("-")
    numbers = [int(x) if x.isdigit() else 0 for x in main.split(".")]
    numbers += [0] * (4 - len(numbers))
    return numbers + ([0, int(re.sub(r"\D", "", pre) or 0)] if pre else [1, 0])


def clean(entry):
    entry = re.sub(r",? closes (\[#\d+\]\([^)]*\)(, )?)+", "", entry)
    entry = re.sub(r" \(\[[0-9a-f]{7}\]\([^)]*\)\)", "", entry)
    entry = re.sub(r" \(\[#\d+\]\([^)]*\)\)", "", entry)
    return re.sub(r"\s{2,}", " ", entry).strip()


def split(entry):
    """("YouTube - Ghost mode", "Allow commenting") of "**YouTube - Ghost mode:** Allow commenting"."""
    scope = re.match(r"\*\*([^*]+):\*\* (.*)", entry)
    return (scope.group(1), scope.group(2)) if scope else ("", entry)


def app_order(scope):
    if scope.startswith("YouTube Music") or scope.startswith("YT Music"):
        return 1
    if scope.startswith("YouTube"):
        return 0
    if scope.startswith("Instagram"):
        return 3
    if scope == "X" or scope.startswith("X "):
        return 4
    return 2


def app_only(scope):
    # "YouTube", "YouTube / YT Music": each entry is a patch of its own (or a change of the whole app).
    return re.fullmatch(r"(YouTube|YouTube Music|YT Music|Instagram|X)( / .*)?", scope) is not None


def changelog(path):
    """(version, text) of each "## " section of a changelog."""
    with open(os.path.join(ROOT, path), encoding="utf-8") as f:
        sections = re.split(r"(?m)^## ", f.read())[1:]
    return [(re.match(r"\[?([0-9][^\]\s]*)", s).group(1), s) for s in sections]


def feature_entries(section):
    for part in re.split(r"(?m)^### ", section)[1:]:
        title, _, items = part.partition("\n")
        if "Features" in title:
            for line in items.splitlines():
                if line.startswith("* "):
                    yield clean(line[2:])


def features(morphe, previous):
    """New features of the Morphe releases after `previous` (the first release: of every release of this
    Morphe version, X.Y.0-dev.N) up to `morphe`, from Morphe's CHANGELOG.md. Reddit and Morphe's credits page
    are not in RLX."""
    base = morphe.split("-")[0]
    found = []
    for release, section in changelog("CHANGELOG.md"):
        if key(release) > key(morphe):
            continue
        if previous and key(release) <= key(previous) or not previous and not release.startswith(base):
            continue
        for entry in feature_entries(section):
            scope, text = split(entry)
            if scope.startswith("Reddit") or scope in MORPHE_SKIP:
                continue
            # "YouTube / YT Music / Reddit" is "YouTube / YT Music" in RLX.
            scope = re.sub(r"\s*/\s*Reddit\b", "", scope)
            entry = f"**{scope}:** {text}" if scope else text
            if entry not in found:  # A change listed again in a later version
                found.append(entry)
    return found


def piko_version(ref=None):
    """The Piko version RLX imported (at the commit `ref`), or None."""
    try:
        if ref:
            text = git("show", f"{ref}:rlx/sources.lock")
        else:
            with open(os.path.join(ROOT, "rlx", "sources.lock"), encoding="utf-8") as f:
                text = f.read()
    except (subprocess.CalledProcessError, OSError):
        return None
    return json.loads(text).get("sources", {}).get("piko", {}).get("version")


def piko_since(version):
    """The Piko version given as PIKO_SINCE, without "v": one of Piko's changelog, so a typing error stops the
    release instead of listing the wrong features."""
    version = version.strip().lstrip("v")
    if version and version not in [release for release, _ in changelog(PIKO_CHANGELOG)]:
        sys.exit(f"No Piko release {version} in {PIKO_CHANGELOG}")
    return version or None


def piko_features(piko, previous):
    """New features of the Piko releases after `previous` up to `piko`, for the Instagram and X patches of
    RLX. Without `previous` (the first release with Piko): since the release before Piko's last stable one,
    so the features of that stable release and of the development versions after it."""
    if not piko or not os.path.exists(os.path.join(ROOT, PIKO_CHANGELOG)):
        return []
    releases = changelog(PIKO_CHANGELOG)
    if not previous:
        stable = sorted((v for v, _ in releases if "-" not in v and key(v) <= key(piko)), key=key)
        previous = stable[-2] if len(stable) > 1 else None
    found = []
    for release, section in releases:
        if key(release) > key(piko) or previous and key(release) <= key(previous):
            continue
        for entry in feature_entries(section):
            scope, text = split(entry)
            if scope not in PIKO_APPS or PIKO_SKIP.search(text):
                continue
            # The X patches of RLX are Piko's patches for the current X app, NewX.
            text = re.sub(r"\bNewX ", "", re.sub(r" (for|in) NewX$", "", text))
            entry = f"**{PIKO_APPS[scope]}:** {text[0].upper()}{text[1:]}"
            if entry not in found:
                found.append(entry)
    return found


def continued(text):
    """`text` after "; " in a line: "Allow commenting" -> "allow commenting", names stay as they are."""
    word = re.match(r"[A-Z][a-z]+\b", text)
    return text[0].lower() + text[1:] if word and word.group() not in NAMES else text


def merge_similar(texts):
    """Changes of a patch that start alike, as one: "Fade the menus when on" and "Fade the menus also when
    default" -> "Fade the menus when on, also when default"."""
    merged = []
    for text in texts:
        words = text.split()
        for i, other in enumerate(merged):
            others = other.split()
            same = 0
            while same < min(len(words), len(others)) and words[same].lower() == others[same].lower():
                same += 1
            if same >= 5 and same < len(words) and same < len(others):
                rests = sorted([" ".join(others[same:]), " ".join(words[same:])],
                               key=lambda rest: rest.startswith("also "))
                merged[i] = " ".join(others[:same]) + " " + ", ".join(rests)
                break
        else:
            merged.append(text)
    return merged


def rlx_features(version, previous, since=None):
    """RLX's own new features of the RLX releases after `previous` up to `version`, as (YouTube and
    YouTube Music, Instagram and X). With `since` (PIKO_SINCE), those of Instagram and X also of the earlier
    RLX releases with a newer Piko version than it, like Piko's own features."""
    youtube, piko = [], []
    if not os.path.exists(os.path.join(ROOT, RLX_FEATURES)):
        return youtube, piko
    for release, section in changelog(RLX_FEATURES):
        if version and key(release) > key(version):
            continue
        earlier = previous and key(release) <= key(previous)
        if earlier:
            its_piko = piko_version(f"v{release}") if since else None
            if not its_piko or key(its_piko) <= key(since):
                continue
        for entry in feature_entries(section):
            target = piko if app_order(split(entry)[0]) >= 3 else youtube
            if earlier and target is youtube:
                continue
            if entry not in target:
                target.append(entry)
    return youtube, piko


def condense(entries):
    """One line per patch ("**YouTube - Ghost mode:** A; b; c"), the patches of an app alphabetically after
    its new patches ("**YouTube:** Add `X` patch", one per line)."""
    lines = {}
    for entry in entries:
        scope, text = split(entry)
        group = (scope, len(lines)) if app_only(scope) else (scope,)
        lines.setdefault(group, []).append(text)
    order = sorted(lines, key=lambda g: (app_order(g[0]), not app_only(g[0]), g[0].lower() if len(g) == 1 else ""))
    result = []
    for group in order:
        texts = merge_similar(lines[group])
        text = "; ".join([texts[0], *[continued(t) for t in texts[1:]]])
        result.append(f"**{group[0]}:** {text}" if group[0] else text)
    return result


def supported_versions():
    """Each app from its newest recommended version up to the newest one."""
    supported = []
    with open(os.path.join(ROOT, "patches-list.json"), encoding="utf-8") as f:
        patches = json.load(f)["patches"]
    # The app name of the patches list, and the name shown (Piko names the current X app NewX).
    for app, shown in (("YouTube", "YouTube"), ("YouTube Music", "YouTube Music"),
                       ("Instagram", "Instagram"), ("NewX", "X")):
        stable, every = set(), set()
        for patch in patches:
            for package in patch.get("compatiblePackages") or []:
                if package.get("name") != app:
                    continue
                for target in package.get("targets") or []:
                    every.add(target["version"])
                    if not target.get("isExperimental"):
                        stable.add(target["version"])
        if not every:
            continue
        newest = max(every, key=key)
        recommended = max(stable, key=key) if stable else None
        if recommended and key(newest) > key(recommended):
            supported.append(f"* **{shown}** {recommended} - {newest}")
        else:
            supported.append(f"* **{shown}** {newest}")
    return supported


def section(title, body, collapsed):
    if not collapsed:
        return [f"## {title}", "", body, ""]
    # A blank line after <summary> and before </details>, or GitHub does not read the Markdown in between.
    return ["<details>", f"<summary><b>{title}</b></summary>", "", body, "", "</details>", ""]


def app_features(app, entries):
    """The entries of `app` in a list of its own: "**X - Glass effect:** A" is "**Glass effect:** A"."""
    found = []
    for entry in entries:
        scope, text = split(entry)
        if scope == app:
            found.append(text)
        elif scope.startswith(f"{app} - "):
            found.append(f"**{scope[len(app) + 3:]}:** {text}")
    return found


def app_notes(app):
    """The new features of Instagram or X since the RLX release PREVIOUS_TAG."""
    if app not in PIKO_APPS.values():
        sys.exit(f"No app {app}: {', '.join(sorted(set(PIKO_APPS.values())))}")
    start = os.environ.get("PREVIOUS_TAG")
    own = rlx_features(os.environ.get("VERSION"), start.lstrip("v") if start else None)[1]
    entries = condense(piko_features(piko_version(), piko_version(start) if start else None) + own)
    return "\n".join(f"* {entry}" for entry in app_features(app, entries))


def main():
    if "--app" in sys.argv[1:]:
        print(app_notes(sys.argv[sys.argv.index("--app") + 1]))
        return

    manager = "--manager" in sys.argv[1:]
    collapsed = not manager and os.environ.get("COLLAPSE", "").strip().lower() == "true"
    morphe = os.environ["MORPHE"]
    start = os.environ.get("PREVIOUS_TAG")
    previous = None
    if start:
        previous = re.search(r"(?m)^version\s*=\s*(\S+)", git("show", f"{start}:gradle.properties")).group(1)
    piko = piko_version()

    based = f"Based on **Morphe Patches {morphe}**"
    if piko:
        based += f" and **Piko {piko}**"
    lines = [based, ""]

    since = piko_since(os.environ.get("PIKO_SINCE", ""))
    own_youtube, own_piko = rlx_features(os.environ.get("VERSION"), start.lstrip("v") if start else None, since)
    youtube = condense(features(morphe, previous) + own_youtube)
    since = since or (piko_version(start) if start else None)
    instagram = condense(piko_features(piko, since) + own_piko)
    lines += ["## ✨ New features", ""]
    for title, new in (("YouTube and YouTube Music", youtube), ("Instagram and X", instagram)):
        if new and instagram:  # Without Piko features, the list needs no title.
            lines += [f"**{title}**", ""]
        if new:
            lines += [*[f"* {e}" for e in new], ""]

    extra = os.environ.get("EXTRA_NOTES", "").strip()
    if extra:
        lines += [extra, ""]

    # Fixes are not listed one by one, neither Morphe's nor RLX's: a label alone, like the app titles above.
    lines += ["**✓ All other improvements**", ""]

    with open(os.path.join(ROOT, "rlx", "extras.md"), encoding="utf-8") as f:
        extras = f.read()
    extras = re.sub(r"(?s)<!--.*?-->", "", extras).strip()
    lines += section("🌟 RLX extras", extras, collapsed)

    if not manager:
        lines += section("📥 Install", (
            "[Add RLX Patches to Morphe Manager](https://morphe.software/add-source?github=RAMiK4/rlx-patches&name=RLX%20Patches)"
            " directly, or add `https://github.com/RAMiK4/rlx-patches` under *Sources → + → Remote*. Then, with"
            " the **RLX Patches** source, apply the latest RLX patches to a supported version of YouTube,"
            " YouTube Music, Instagram or X."), collapsed)

    supported = supported_versions()
    if supported:
        lines += section("📱 Supported versions", "\n".join(supported), collapsed)

    if manager:
        # No "## [version](link) (date)" line: Morphe Manager shows it as it is, as a section of its own,
        # and shows the version above the notes anyway.
        lines = ["#" + line if line.startswith("## ") else line for line in lines]

    print("\n".join(lines).strip())


if __name__ == "__main__":
    main()
