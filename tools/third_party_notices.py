"""Writes THIRD-PARTY-NOTICES.txt: the open-source code shipped inside lean-launcher.exe and
lean-client.jar, with each project's license text.

Run from anywhere after changing dependencies (Cargo.lock or the client's `shade` jars):

    python tools/third_party_notices.py

Launcher: every crate compiled into the Windows exe (normal dependencies only; build scripts,
proc macros and dev dependencies never end up in the exe). License files come from the crate
sources cargo already downloaded. Crates whose published package has no license file, and
Mixin, use the texts in tools/notices-extra/, taken from each project's repository.

Not covered, because they are not shipped: Minecraft and the libraries the launcher downloads
from Mojang and Maven Central at run time, and OptiFine, which players import themselves.
"""

import hashlib
import json
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
EXTRA = os.path.join(ROOT, "tools", "notices-extra")
OUT = os.path.join(ROOT, "THIRD-PARTY-NOTICES.txt")
TARGET = "x86_64-pc-windows-gnu"

LICENSE_FILE = re.compile(r"(?i)^(licen[cs]e|copying|notice|copyright|unlicense|ofl|ufl)")
LICENSE_EXT = {"", ".txt", ".md", ".mit", ".apache", ".apache2", ".bsd", ".unicode", ".zlib", ".boost"}
SKIP_DIRS = {"src", "tests", "benches", "examples", "target", ".git", ".github"}

# Published crates that ship no license file: texts from their repositories.
EGUI = ["egui-LICENSE-MIT", "egui-LICENSE-APACHE"]
FALLBACK = {
    "eframe": EGUI, "egui": EGUI, "egui-winit": EGUI, "egui_glow": EGUI, "ecolor": EGUI,
    "emath": EGUI, "epaint": EGUI, "epaint_default_fonts": EGUI,
    "clipboard-win": ["clipboard-win-LICENSE"],
    "winapi-x86_64-pc-windows-gnu": ["winapi-LICENSE-MIT"],
}

# Shaded into lean-client.jar by client/build.gradle.kts (the `shade` configuration).
CLIENT_JAR = [
    {
        "name": "Mixin", "version": "0.7.11-SNAPSHOT", "license": "MIT",
        "repository": "https://github.com/SpongePowered/Mixin",
        # The license file has no copyright line; this one is from Mixin's source headers.
        "texts": [("Copyright (c) SpongePowered <https://www.spongepowered.org>\nCopyright (c) contributors\n\n"
                   + open(os.path.join(EXTRA, "mixin-LICENSE.txt"), encoding="utf-8").read())],
    },
]


def read(path):
    with open(path, "rb") as f:
        raw = f.read()
    try:
        text = raw.decode("utf-8-sig")
    except UnicodeDecodeError:
        text = raw.decode("cp1252", errors="replace")  # a few old files: Latin-1 "©"
    return text.replace("\r\n", "\n").strip() + "\n"


def shipped_crates():
    meta = json.loads(subprocess.run(
        ["cargo", "metadata", "--format-version", "1", "--filter-platform", TARGET],
        cwd=os.path.join(ROOT, "launcher"), capture_output=True, check=True, text=True,
    ).stdout)
    pkgs = {p["id"]: p for p in meta["packages"]}
    nodes = {n["id"]: n for n in meta["resolve"]["nodes"]}

    def proc_macro(p):
        return any("proc-macro" in t["kind"] for t in p["targets"])

    seen, stack = set(), [meta["resolve"]["root"]]
    while stack:
        pid = stack.pop()
        if pid in seen:
            continue
        seen.add(pid)
        for dep in nodes[pid]["deps"]:
            normal = any(k["kind"] is None for k in dep["dep_kinds"])
            if normal and not proc_macro(pkgs[dep["pkg"]]):
                stack.append(dep["pkg"])
    # source None: this repository's own code (the launcher, the webbrowser stub).
    crates = [pkgs[i] for i in seen if pkgs[i]["source"]]
    return sorted(crates, key=lambda p: (p["name"].lower(), p["version"]))


def license_texts(pkg):
    base = os.path.dirname(pkg["manifest_path"])
    found = []
    for dirpath, dirs, files in os.walk(base):
        dirs[:] = sorted(d for d in dirs if d not in SKIP_DIRS)
        for f in sorted(files):
            if LICENSE_FILE.match(f) and os.path.splitext(f)[1].lower() in LICENSE_EXT:
                found.append(read(os.path.join(dirpath, f)))
    for name in FALLBACK.get(pkg["name"], []):
        text = read(os.path.join(EXTRA, name))
        if text not in found:
            found.append(text)
    return found


def main():
    entries = []
    for p in shipped_crates():
        texts = license_texts(p)
        if not texts:
            sys.exit(f"no license text for {p['name']} {p['version']} ({p['license']}): "
                     "add one to tools/notices-extra and FALLBACK")
        entries.append(("launcher", p["name"], p["version"], p.get("license") or "?",
                        p.get("repository") or "", texts))
    for c in CLIENT_JAR:
        entries.append(("client", c["name"], c["version"], c["license"], c["repository"], c["texts"]))

    def text_key(t):
        return hashlib.sha256(re.sub(r"\s+", " ", t).encode()).hexdigest()

    # Identical texts (the Apache 2.0 text, for one) are printed once.
    text_ids, texts = {}, []
    for e in entries:
        for t in e[5]:
            key = text_key(t)
            if key not in text_ids:
                text_ids[key] = len(texts) + 1
                texts.append((t, []))
            texts[text_ids[key] - 1][1].append(f"{e[1]} {e[2]}")

    line = "=" * 78
    out = [
        "Lean Launcher and Lean Client: third-party notices",
        "",
        "Lean Launcher (lean-launcher.exe) and Lean Client (lean-client.jar) include the",
        "open-source software listed below. Each part is used under its license, reproduced",
        "in full in part 3. Where a project offers a choice of licenses (\"MIT OR",
        "Apache-2.0\"), all the license texts it ships are reproduced.",
        "",
        "option-ext is used unmodified under the Mozilla Public License 2.0; its source code",
        "is available at https://crates.io/crates/option-ext and from its repository below.",
        "",
        "Lean is not an official Minecraft product. It is not approved by or associated",
        "with Mojang or Microsoft. Minecraft is not included: the launcher downloads it from",
        "Mojang on the player's PC. OptiFine is not included either.",
        "",
        "Generated by tools/third_party_notices.py.",
        "",
    ]
    for part, title in (("launcher", "1. In lean-launcher.exe"), ("client", "2. In lean-client.jar")):
        out += [line, title, line, ""]
        for e in entries:
            if e[0] != part:
                continue
            refs = ", ".join(f"[{text_ids[text_key(t)]}]" for t in e[5])
            out.append(f"{e[1]} {e[2]}  ({e[3]})  license text {refs}")
            if e[4]:
                out.append(f"    {e[4]}")
        out.append("")
    out += [line, "3. License texts", line, ""]
    for i, (t, users) in enumerate(texts, 1):
        out += ["-" * 78, f"[{i}] Used by: {', '.join(users)}", "-" * 78, "", t]
    with open(OUT, "w", encoding="utf-8", newline="\r\n") as f:
        f.write("\n".join(out))
    print(f"{OUT}: {sum(1 for e in entries if e[0] == 'launcher')} launcher crates, "
          f"{sum(1 for e in entries if e[0] == 'client')} client parts, {len(texts)} distinct license texts")


if __name__ == "__main__":
    main()
