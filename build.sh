#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

VERSION="1.0.0"
CACHE="$ROOT/.cache"
BUILD="$ROOT/build"

find_jdk() {
    for candidate in "${JDK25_HOME:-}" "${JAVA_HOME:-}" \
        "$HOME"/.workbuddy/binaries/jdk/jdk-25*/Contents/Home "$HOME"/.workbuddy/binaries/jdk/jdk-25*; do
        if [ -n "${candidate:-}" ] && [ -x "${candidate}/bin/javac" ]; then
            major="$("${candidate}/bin/javac" -version 2>&1 | sed -n 's/javac \([0-9][0-9]*\).*/\1/p' | head -1)"
            if [ "${major:-0}" -ge 25 ] 2>/dev/null; then
                echo "${candidate}"
                return 0
            fi
        fi
    done
    if [ -x /usr/libexec/java_home ]; then
        discovered="$(/usr/libexec/java_home -v 25 2>/dev/null || true)"
        if [ -n "$discovered" ] && [ -x "${discovered}/bin/javac" ]; then
            echo "${discovered}"
            return 0
        fi
    fi
    echo "error: JDK 25 required" >&2
    exit 1
}

JDK="$(find_jdk)"
FABRIC_LOADER="$(find "$HOME/.gradle/caches/modules-2/files-2.1/net.fabricmc/fabric-loader" \
    -name 'fabric-loader-0.20.1.jar' | head -1)"
MIXIN="$(find "$HOME/.gradle/caches/modules-2/files-2.1/net.fabricmc/sponge-mixin" \
    -name 'sponge-mixin-0.17.5*.jar' | head -1)"

if [ -z "$FABRIC_LOADER" ] || [ -z "$MIXIN" ]; then
    echo "error: cached Fabric Loader / Mixin jars not found" >&2
    exit 1
fi

LIBS="$(find "$CACHE/libs" -name '*.jar' -size +1k | tr '\n' ':')"
find "$ROOT/src/main/java" -name '*.java' | sort > "$BUILD/sources.txt"

echo "verifying all five Minecraft versions"
for mc in 26.1 26.2 26.3 26.4 26.4.1; do
    out="$BUILD/check-$mc"
    rm -rf "$out"
    mkdir -p "$out"
    "$JDK/bin/javac" --release 25 -encoding UTF-8 \
        -cp "$CACHE/client-$mc.jar:$FABRIC_LOADER:$MIXIN:$LIBS" \
        -d "$out" @"$BUILD/sources.txt"
    echo "  $mc OK"
done

CLASSES="$BUILD/classes"
rm -rf "$CLASSES"
mkdir -p "$CLASSES"
"$JDK/bin/javac" --release 25 -encoding UTF-8 \
    -cp "$CACHE/client-26.4.1.jar:$FABRIC_LOADER:$MIXIN:$LIBS" \
    -d "$CLASSES" @"$BUILD/sources.txt"

cp -R "$ROOT/src/main/resources/." "$CLASSES/"
mkdir -p "$CLASSES/META-INF"
cp "$ROOT/LICENSE" "$CLASSES/META-INF/LICENSE"
cp "$ROOT/assets/icon.png" "$CLASSES/assets/sandboxrollback/icon.png"
cp "$ROOT/assets/icon_64.png" "$CLASSES/assets/sandboxrollback/icon_64.png"
cp "$ROOT/assets/icon.png" "$CLASSES/logo.png"
cp "$ROOT/assets/logo.png" "$CLASSES/banner.png"

mkdir -p "$BUILD/libs"

FABRIC_STAGE="$BUILD/fabric-stage"
rm -rf "$FABRIC_STAGE"
cp -R "$CLASSES" "$FABRIC_STAGE"
rm -f "$FABRIC_STAGE/META-INF/mods.toml"

FABRIC_JAR="$BUILD/libs/sandbox-rollback-fabric-$VERSION.jar"
rm -f "$FABRIC_JAR"
"$JDK/bin/jar" --create --file "$FABRIC_JAR" -C "$FABRIC_STAGE" .

FORGE_STAGE="$BUILD/forge-stage"
rm -rf "$FORGE_STAGE"
cp -R "$CLASSES" "$FORGE_STAGE"
rm -f "$FORGE_STAGE/fabric.mod.json"
rm -rf "$FORGE_STAGE/team/shit/sandboxrollback/fabric"
printf 'Manifest-Version: 1.0\nMixinConfigs: sandboxrollback.mixins.json\n\n' > "$BUILD/forge-manifest.mf"

FORGE_JAR="$BUILD/libs/sandbox-rollback-forge-$VERSION.jar"
rm -f "$FORGE_JAR"
"$JDK/bin/jar" --create --file "$FORGE_JAR" \
    --manifest "$BUILD/forge-manifest.mf" -C "$FORGE_STAGE" .

echo "outputs:"
echo "  $FABRIC_JAR"
echo "  $FORGE_JAR"
