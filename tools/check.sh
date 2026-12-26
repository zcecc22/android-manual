#!/bin/bash
# Checks the manual: structure, the Kotlin essentials on the JVM, and chapters 05-38 as an Android project under Robolectric.
# usage: tools/check.sh [--fill]     --fill writes observed values where the text has "// => ?"
# Needs the Android SDK (ANDROID_HOME) with platform 37.2 and build-tools 37.0.0.
set -euo pipefail
T=$(cd "$(dirname "$0")" && pwd); cd "$T/.."; W=$T/.work; G=$T/project
"$T/setup.sh"; export JAVA_HOME=$W/jdk
python3 "$T/structure.py"
python3 "$T/examples.py" ${1:+"$1"} "$T/side/essentials" docs/0[1-4]-*.md

rm -rf "$W"/out/a-* "$W/out/behaviours.txt" "$W/md"; mkdir -p "$W/md"
cp docs/0[5-9]-*.md docs/[123]*.md "$W/md/"
cp CHEATSHEET.md "$W/md/39-cheatsheet.md"; cp STYLE.md "$W/md/40-style.md"
[ "${1:-}" = --fill ] && { rm "$W"/md/[0-3][0-8]-*.md "$W"/md/[012]9-*.md; ln -s "$T"/../docs/0[5-9]-*.md "$T"/../docs/[123]*.md "$W/md/"; }
python3 "$T/examples.py" --emit "$G/app/src/main/kotlin/gen" "$T/side" "$G/app/src/test/kotlin/gen" "$W"/md/*.md > "$W/out/emit.log"
python3 "$T/behaviours.py"
if ! (cd "$G" && ./gradlew --console=plain :app:testDebugUnitTest --rerun :app:assembleRelease) > "$W/out/gradle.log" 2>&1; then
  grep -E '^e: |FAILED|What went wrong' -A4 "$W/out/gradle.log" | head -60; echo "full log: $W/out/gradle.log"; exit 1
fi
python3 "$T/examples.py" --check ${1:+"$1"}
diff "$T/behaviours/expected.txt" <(sed -E "s/ch[0-9]+\.b[0-9]+\.//g" "$W/out/behaviours.txt" | LC_ALL=C sort) && echo "behaviours: OK"
