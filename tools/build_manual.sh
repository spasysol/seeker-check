#!/usr/bin/env bash
# Manual APK build for Seeker Check — used because the Gradle daemon cannot
# run in this sandbox: Java TCP (incl. loopback client<->daemon) is blocked
# by the sandbox ("other_tcp" = Deny). Every step here uses only local file
# I/O (kotlinc/aapt2/d8/zipalign/apksigner) plus deps pre-downloaded by
# tools/resolve_deps.py via python/curl.
#
# Usage: bash tools/build_manual.sh [COINGECKO_API_KEY]
# Output: build-manual/app-debug.apk
set -euo pipefail

PROJ="$(cd "$(dirname "$0")/.." && pwd)"
SDK="$HOME/android/sdk"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"
DEPS="$HOME/android/seeker-deps"
KOTLINC_HOME="$HOME/android/kotlinc"
JAVA_HOME="$HOME/android/jdk-17.0.21.1+2"
export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
OUT="$PROJ/build-manual"
KEY="${1:-${COINGECKO_API_KEY:-}}"

mkdir -p "$OUT/aar" "$OUT/classes" "$OUT/dex" "$OUT/r-gen" "$OUT/res-compiled"

python3 - "$PROJ" "$DEPS" "$OUT" <<'PYEOF'
import json, os, sys, zipfile, re
proj, deps, out = sys.argv[1:4]
man = json.load(open(os.path.join(deps, "manifest.json")))
jars, aars, pkgs = [], [], []
for m in man:
    if m.get("plugin"):
        continue
    p = m["path"]
    if m["ext"] == "aar":
        aars.append(m)
    else:
        jars.append(p)
# extract AARs — keyed by GROUP + artifact: several groups publish the
# same artifact name (androidx.core:core vs androidx.test:core, etc.) and
# a bare artifact-name dir lets one AAR silently overwrite another's
# res/ and classes.jar (this broke the core AAR's values.xml).
for m in aars:
    dest = os.path.join(out, "aar", f"{m['group']}__{m['artifact']}")
    os.makedirs(dest, exist_ok=True)
    with zipfile.ZipFile(m["path"]) as z:
        z.extractall(dest)
    cj = os.path.join(dest, "classes.jar")
    if os.path.exists(cj):
        jars.append(cj)
    # package name from AAR manifest (plain-text XML)
    man_xml = os.path.join(dest, "AndroidManifest.xml")
    pkg = None
    if os.path.exists(man_xml):
        txt = open(man_xml, encoding="utf-8", errors="ignore").read()
        mm = re.search(r'package="([^"]+)"', txt)
        pkg = mm.group(1) if mm else None
    pkgs.append((m["artifact"], dest, pkg))
with open(os.path.join(out, "classpath.txt"), "w") as f:
    f.write(":".join(jars))
with open(os.path.join(out, "aar-packages.json"), "w") as f:
    json.dump([{"artifact": a, "dir": d, "package": p} for a, d, p in pkgs], f)
print(f"jars on classpath: {len(jars)}, aars: {len(aars)}")
PYEOF

CP="$(cat "$OUT/classpath.txt")"

# ---- 1. aapt2 compile: app resources + each AAR's res/ ----
"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$OUT/res-compiled/app.zip"
python3 - "$OUT" "$BT/aapt2" <<'PYEOF'
import json, os, subprocess, sys
out, aapt2 = sys.argv[1:3]
pkgs = json.load(open(os.path.join(out, "aar-packages.json")))
for p in pkgs:
    res = os.path.join(p["dir"], "res")
    if os.path.isdir(res) and os.listdir(res):
        safe = p["dir"].split(os.sep)[-1]
        target = os.path.join(out, "res-compiled", safe + ".zip")
        subprocess.run([aapt2, "compile", "--dir", res, "-o", target], check=True)
        p["res_zip"] = target
    else:
        p["res_zip"] = None
json.dump(pkgs, open(os.path.join(out, "aar-packages.json"), "w"))
print("aapt2 compile done")
PYEOF

# ---- 2. aapt2 link ----
LINK_ARGS=(
  "$BT/aapt2" link
  -o "$OUT/app-unsigned.apk"
  -I "$PLATFORM"
  --manifest "$PROJ/app/src/main/AndroidManifest.xml"
  --min-sdk-version 26 --target-sdk-version 34
  --version-code 1 --version-name 1.0
  --auto-add-overlay
  --java "$OUT/r-gen"
  -R "$OUT/res-compiled/app.zip"
)
while IFS= read -r line; do LINK_ARGS+=("$line"); done < <(python3 -c "
import json
pkgs = json.load(open('$OUT/aar-packages.json'))
# Pairing rule for aapt2 link: the Nth -R file (after the app's own) gets the
# Nth --extra-packages entry. Only AARs that actually produced a res zip
# may appear, otherwise every later package shifts by one and references
# resolve against the wrong package.
for p in pkgs:
    if p.get('res_zip') and p.get('package'):
        print('--extra-packages'); print(p['package'])
        print('-R'); print(p['res_zip'])
")
echo "LINK-ARGS:"; printf "%s
" "${LINK_ARGS[@]}" > /tmp/seeker-link-args.txt; "${LINK_ARGS[@]}"
echo "aapt2 link done"

# ---- 3. Generate BuildConfig.java (key passed on the command line only) ----
mkdir -p "$OUT/gen/com/spasysol/seekercheck"
USE_PRO="false"; [ -n "$KEY" ] && USE_PRO="true"
cat > "$OUT/gen/com/spasysol/seekercheck/BuildConfig.java" <<EOF
package com.spasysol.seekercheck;
public final class BuildConfig {
  public static final boolean DEBUG = true;
  public static final String APPLICATION_ID = "com.spasysol.seekercheck";
  public static final String BUILD_TYPE = "debug";
  public static final int VERSION_CODE = 1;
  public static final String VERSION_NAME = "1.0";
  public static final String COINGECKO_API_KEY = "$KEY";
  public static final boolean USE_PRO_API = $USE_PRO;
}
EOF

# ---- 4. kotlinc via kotlin-compiler-embeddable (the CLI's kotlin-compiler.jar
# uses the non-relocated com.intellij API, while the Compose plugin 1.7.8 /
# embeddable 2.0.21 is built against the relocated org.jetbrains.kotlin.com
# .intellij API — mixing them gives AbstractMethodError. The embeddable
# compiler is the same one Gradle uses.) ----
COMPOSE_PLUGIN="$DEPS/compose-plugin-2.0.21.jar"
KOTLINC_CP="$HOME/android/kotlin-compiler-embeddable-2.0.21.jar:$DEPS/org.jetbrains.kotlin/kotlin-stdlib/2.0.21/kotlin-stdlib-2.0.21.jar:$KOTLINC_HOME/lib/kotlin-script-runtime.jar:$KOTLINC_HOME/lib/annotations-13.0.jar:$KOTLINC_HOME/lib/kotlin-reflect.jar:$HOME/android/trove4j.jar:$DEPS/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.1/kotlinx-coroutines-core-jvm-1.8.1.jar"
find "$PROJ/app/src/main/java" -name "*.kt" > "$OUT/sources.txt"
find "$OUT/r-gen" -name "*.java" >> "$OUT/sources.txt"
echo "$OUT/gen/com/spasysol/seekercheck/BuildConfig.java" >> "$OUT/sources.txt"
"$JAVA_HOME/bin/java" -cp "$KOTLINC_CP" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib \
  -jvm-target 17 \
  -cp "$PLATFORM:$CP" \
  -Xplugin="$COMPOSE_PLUGIN" \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"
echo "kotlinc done"

# ---- 5. d8: dex app classes + every jar on the classpath ----
# (d8 rejects a bare classes dir — it trips over .kotlin_module files —
# so jar the compiled classes first.)
(cd "$OUT/classes" && "$JAVA_HOME/bin/jar" cf "$OUT/app-classes.jar" .)
# Filter dex inputs: drop metadata-only jars (no .class files — e.g. the
# multiplatform kotlinx-coroutines-core jar; the -jvm variant carries the
# classes) and test-only frameworks (mockito/junit/androidx.test) that
# leak in as transitive deps of MWA; they are never referenced at runtime
# and some trip d8's dexer (NPE on a null string).
python3 - "$OUT" "$DEPS" <<'PYEOF'
import json, os, re, sys, zipfile
out, deps = sys.argv[1:3]
man = json.load(open(os.path.join(deps, "manifest.json")))
TEST_PREFIXES = ("androidx.test", "org.junit", "junit",
                 "org.mockito", "org.objenesis", "net.bytebuddy",
                 "org.hamcrest", "org.opentest4j", "org.apiguardian")


def vkey(v):
    parts = []
    for p in re.split(r"[.\-]", v):
        parts.append((0, int(p)) if p.isdigit() else (1, p))
    return parts


# Collect kept jars (same filters as before) …
cands = []
for m in man:
    if m.get("plugin"):
        continue
    p = m["path"]
    if m["group"].startswith(TEST_PREFIXES):
        continue
    if m["ext"] == "aar":
        cj = os.path.join(out, "aar", f"{m['group']}__{m['artifact']}", "classes.jar")
        if os.path.exists(cj):
            cands.append((m["group"], m["artifact"], m["version"], cj))
        continue
    if m["ext"] == "jar":
        try:
            with zipfile.ZipFile(p) as z:
                has_class = any(n.endswith(".class") for n in z.namelist())
        except Exception:
            has_class = False
        if has_class:
            cands.append((m["group"], m["artifact"], m["version"], p))

# … then de-duplicate by class: KMP libraries ship the same class in both
# the legacy -ktx jar and the newer -jvm jar (e.g. ArrayMapKt in
# collection-ktx:1.2.0 and collection-jvm:1.4.0). d8 fails on duplicates,
# so keep each class once — prefer -jvm variants, then newer versions.
cands.sort(key=lambda c: (c[1].endswith("-jvm"), vkey(c[2])), reverse=True)
dex_dir = os.path.join(out, "dex-jars")
os.makedirs(dex_dir, exist_ok=True)
seen_classes, seen_entries, kept = set(), set(), []
for g, a, v, p in cands:
    target = os.path.join(dex_dir, f"{g}__{a}-{v}.jar")
    n_in = n_out = 0
    with zipfile.ZipFile(p) as zin, zipfile.ZipFile(target, "w", zipfile.ZIP_STORED) as zout:
        for item in zin.infolist():
            n_in += 1
            if item.is_dir():
                continue
            name = item.filename
            if name.endswith(".class"):
                if name in seen_classes:
                    continue
                seen_classes.add(name)
            elif name in seen_entries:
                continue
            else:
                seen_entries.add(name)
            zout.writestr(item, zin.read(item.filename))
            n_out += 1
    if n_out:
        kept.append(target)
    print(f"  dex-jar {a}:{v} {n_in}->{n_out}")
with open(os.path.join(out, "dex-inputs.txt"), "w") as f:
    f.write("\n".join(kept))
print(f"dex inputs: {len(kept)} jars, {len(seen_classes)} classes")
PYEOF
mapfile -t D8_JARS < "$OUT/dex-inputs.txt"
# Dex with standalone R8 8.5.35 (the version AGP 8.5 uses): the d8 shipped
# in build-tools 34.0.0 (8.2.2-dev) NPEs on lifecycle-livedata-core's
# LiveData$1.class; R8 8.5.35 dexes it fine.
R8_JAR="$HOME/android/r8-8.5.35.jar"
if [ ! -f "$R8_JAR" ]; then
  curl -sL -o "$R8_JAR" "https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.5.35/r8-8.5.35.jar"
fi
"$JAVA_HOME/bin/java" -cp "$R8_JAR" com.android.tools.r8.D8 \
  --output "$OUT/dex" --lib "$PLATFORM" --min-api 26 \
  "$OUT/app-classes.jar" "${D8_JARS[@]}"
echo "d8 done"

# ---- 6. add dex, align, sign ----
cd "$OUT/dex" && zip -q -r "$OUT/app-unsigned.apk" classes*.dex && cd "$PROJ"
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"
if [ ! -f "$OUT/debug.keystore" ]; then
  keytool -genkeypair -keystore "$OUT/debug.keystore" -alias androiddebugkey \
    -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" -noprompt
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/app-debug.apk" "$OUT/app-aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/app-debug.apk"
# (the brace group returns 0 even when `head` closes the pipe early)
{ "$BT/aapt2" dump badging "$OUT/app-debug.apk" || true; } | head -12
ls -la "$OUT/app-debug.apk"
echo "BUILD OK: $OUT/app-debug.apk"
