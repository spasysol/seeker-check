#!/usr/bin/env python3
"""Resolve + download the Android app's Maven dependencies with curl-free
urllib (the sandbox allows python TCP; Java TCP is blocked, so Gradle
cannot do this here). BFS over POMs, Gradle-style newest-version-wins.

Usage: python3 resolve_deps.py [out_dir]
Outputs: out_dir/<group>/<artifact>/<version>/*.aar|*.jar + manifest.json
"""
import json
import os
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET

BASE = "https://repo.maven.apache.org/maven2"
# AndroidX / Compose live on Google Maven, not Maven Central — try both.
REPOS = [
    "https://dl.google.com/dl/android/maven2",
    "https://repo.maven.apache.org/maven2",
]
NS = "{http://maven.apache.org/POM/4.0.0}"
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser(
    "~/android/seeker-deps")

BOM = ("androidx.compose", "compose-bom", "2024.09.00")

ROOTS = [
    ("androidx.core", "core-ktx", "1.13.1"),
    ("androidx.lifecycle", "lifecycle-runtime-compose", "2.8.5"),
    ("androidx.lifecycle", "lifecycle-viewmodel-compose", "2.8.5"),
    ("androidx.activity", "activity-compose", "1.9.2"),
    ("androidx.compose.ui", "ui", None),               # via BOM
    ("androidx.compose.ui", "ui-graphics", None),       # via BOM
    ("androidx.compose.ui", "ui-tooling-preview", None),  # via BOM
    ("androidx.compose.material3", "material3", None),  # via BOM
    ("androidx.datastore", "datastore-preferences", "1.1.1"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-android", "1.8.1"),
    ("com.squareup.retrofit2", "retrofit", "2.11.0"),
    ("com.squareup.retrofit2", "converter-gson", "2.11.0"),
    ("com.squareup.okhttp3", "okhttp", "4.12.0"),
    ("com.squareup.okhttp3", "logging-interceptor", "4.12.0"),
    ("com.solanamobile", "mobile-wallet-adapter-clientlib-ktx", "2.0.0"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.0.21"),
]

# Compose compiler plugin: NOT downloaded — kotlinc 2.0.21 already bundles
# compose-compiler.jar in kotlinc/lib/ (the 1.7.8-equivalent plugin), and
# androidx.compose.compiler:compiler stops at 1.5.15 on Google Maven.
EXTRA_JARS = []


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "seeker-check-resolver/1.0"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def fetch_any(path):
    """Try each Maven repo in order; return (bytes, repo_base)."""
    last = None
    for base in REPOS:
        try:
            return fetch(base + path), base
        except Exception as e:
            last = e
    raise last


def _path(g, a, v, name):
    return f"/{g.replace('.', '/')}/{a}/{v}/{name}"


def pom_url(g, a, v):
    return _path(g, a, v, f"{a}-{v}.pom")


def artifact_url(g, a, v, ext):
    return _path(g, a, v, f"{a}-{v}.{ext}")


def text(el, tag):
    c = el.find(f"{NS}{tag}")
    return c.text.strip() if c is not None and c.text else None


def parse_version(v):
    parts = []
    for p in re.split(r"[.\-]", v):
        parts.append((0, int(p)) if p.isdigit() else (1, p))
    return parts


def latest_in_range(g, a, rng):
    """Pick newest release version satisfying a Maven version range."""
    rng = rng.strip()
    single = re.match(r"^\[([^\],]+)\]$", rng)
    if single:
        return single.group(1)
    m = re.match(r"[\[\(]([^,]*),([^,\]\)]*)[\]\)]", rng)
    if not m:
        return None
    lo, hi = m.group(1).strip(), m.group(2).strip()
    lo_inc = rng.strip().startswith("[")
    hi_inc = rng.strip().endswith("]")
    meta, _ = fetch_any(f"/{g.replace('.', '/')}/{a}/maven-metadata.xml")
    root = ET.fromstring(meta)
    versions = [v.text for v in root.findall(f".//{NS}version") if v.text]
    cands = []
    for v in versions:
        if lo and (parse_version(v) < parse_version(lo) or
                   (parse_version(v) == parse_version(lo) and not lo_inc)):
            continue
        if hi and (parse_version(v) > parse_version(hi) or
                   (parse_version(v) == parse_version(hi) and not hi_inc)):
            continue
        cands.append(v)
    return max(cands, key=parse_version) if cands else None


class Pom:
    def __init__(self, g, a, v):
        self.g, self.a, self.v = g, a, v
        self.xml = ET.fromstring(fetch_any(pom_url(g, a, v))[0])
        self.props = {}
        self.mgmt = {}   # (g,a) -> version
        self.parent = None
        self._collect()

    def _collect(self):
        parent = self.xml.find(f"{NS}parent")
        if parent is not None:
            pg, pa, pv = (text(parent, "groupId"), text(parent, "artifactId"),
                          text(parent, "version"))
            if pg and pa and pv:
                try:
                    self.parent = Pom(pg, pa, self._subst(pv, {}))
                except Exception as e:
                    print(f"  warn: parent {pg}:{pa}:{pv} unreachable: {e}")
        # properties: parent first, then own (own wins)
        if self.parent:
            self.props.update(self.parent.props)
            self.mgmt.update(self.parent.mgmt)
        props = self.xml.find(f"{NS}properties")
        if props is not None:
            for c in props:
                tag = c.tag.replace(NS, "")
                if c.text:
                    self.props[tag] = c.text.strip()
        # dependencyManagement
        mgmt = self.xml.find(f"{NS}dependencyManagement/{NS}dependencies")
        if mgmt is not None:
            for d in mgmt.findall(f"{NS}dependency"):
                dg, da, dv = (text(d, "groupId"), text(d, "artifactId"),
                              text(d, "version"))
                if dg and da and dv:
                    self.mgmt[(dg, da)] = self._subst(dv, self.props)
        # <project><version> may be inherited
        if not self.v:
            self.v = text(self.xml, "version") or (self.parent.v if self.parent else None)

    def _subst(self, s, props):
        def repl(m):
            key = m.group(1)
            return props.get(key, self.props.get(key, m.group(0)))
        for _ in range(5):
            ns = re.sub(r"\$\{([^}]+)\}", repl, s)
            if ns == s:
                break
            s = ns
        return s

    def packaging(self):
        return text(self.xml, "packaging") or "jar"

    def dependencies(self):
        out = []
        deps = self.xml.find(f"{NS}dependencies")
        if deps is None:
            return out
        for d in deps.findall(f"{NS}dependency"):
            scope = text(d, "scope") or "compile"
            if scope not in ("compile", "runtime"):
                continue
            if text(d, "optional") == "true":
                continue
            dg, da = text(d, "groupId"), text(d, "artifactId")
            dv = text(d, "version")
            if not dg or not da:
                continue
            if not dv:
                dv = self.mgmt.get((dg, da))
            if not dv:
                print(f"  warn: no version for {dg}:{da} (from {self.g}:{self.a})")
                continue
            dv = self._subst(dv, self.props)
            if dv.startswith("[") or dv.startswith("("):
                dv = latest_in_range(dg, da, dv) or dv
            excl = set()
            ex = d.find(f"{NS}exclusions")
            if ex is not None:
                for e in ex.findall(f"{NS}exclusion"):
                    eg, ea = text(e, "groupId"), text(e, "artifactId")
                    if eg and ea:
                        excl.add((eg, ea))
            out.append((dg, da, dv, excl))
        return out


def main():
    os.makedirs(OUT, exist_ok=True)
    bom = Pom(*BOM)
    print(f"BOM {BOM} loaded, {len(bom.mgmt)} managed versions")
    chosen = {}   # (g,a) -> version (newest wins)
    poms = {}

    def want(g, a, v):
        key = (g, a)
        if key in chosen:
            if parse_version(v) > parse_version(chosen[key]):
                chosen[key] = v
                return True
            return False
        chosen[key] = v
        return True

    queue = []
    for g, a, v in ROOTS:
        if v is None:
            v = bom.mgmt.get((g, a))
            if not v:
                raise SystemExit(f"no BOM version for {g}:{a}")
        queue.append((g, a, v, set()))

    seen_poms = set()
    while queue:
        g, a, v, excl = queue.pop(0)
        if (g, a) in excl:
            continue
        if not want(g, a, v):
            continue
        key = (g, a, chosen[(g, a)])
        if key in seen_poms:
            continue
        seen_poms.add(key)
        try:
            pom = Pom(g, a, chosen[(g, a)])
        except Exception as e:
            print(f"FAIL pom {g}:{a}:{chosen[(g,a)]}: {e}")
            raise
        poms[key] = pom
        for dg, da, dv, dex in pom.dependencies():
            queue.append((dg, da, dv, dex))

    print(f"resolved {len(chosen)} artifacts")
    manifest = []
    for (g, a), v in sorted(chosen.items()):
        pom = poms.get((g, a, v))
        ext = "aar" if (pom and pom.packaging() == "aar") else "jar"
        d = os.path.join(OUT, g, a, v)
        os.makedirs(d, exist_ok=True)
        pom_path = os.path.join(d, f"{a}-{v}.pom")
        if not os.path.exists(pom_path):
            open(pom_path, "wb").write(fetch_any(pom_url(g, a, v))[0])
        art_path = os.path.join(d, f"{a}-{v}.{ext}")
        if not os.path.exists(art_path):
            try:
                open(art_path, "wb").write(fetch_any(artifact_url(g, a, v, ext))[0])
            except Exception as e:
                if ext == "aar":
                    # some Android libs ship jar only despite aar packaging
                    ext = "jar"
                    art_path = os.path.join(d, f"{a}-{v}.{ext}")
                    open(art_path, "wb").write(fetch_any(artifact_url(g, a, v, ext))[0])
                else:
                    raise
        manifest.append({"group": g, "artifact": a, "version": v,
                         "ext": ext, "path": art_path})
        print(f"  {g}:{a}:{v} ({ext})")

    # extra plugin jars (compose compiler)
    for g, a, v, ext in EXTRA_JARS:
        d = os.path.join(OUT, g, a, v)
        os.makedirs(d, exist_ok=True)
        p = os.path.join(d, f"{a}-{v}.{ext}")
        if not os.path.exists(p):
            open(p, "wb").write(fetch_any(artifact_url(g, a, v, ext))[0])
        manifest.append({"group": g, "artifact": a, "version": v,
                         "ext": ext, "path": p, "plugin": True})
        print(f"  {g}:{a}:{v} ({ext}, plugin)")

    with open(os.path.join(OUT, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=2)
    print(f"manifest: {os.path.join(OUT, 'manifest.json')}")


if __name__ == "__main__":
    main()
