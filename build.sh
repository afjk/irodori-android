#!/bin/sh
set -eu
cd "$(dirname "$0")"
root=$PWD
mode=${1:-debug}
case "$mode" in
    debug|release) ;;
    *) echo 'Usage: ./build.sh [debug|release]' >&2; exit 2 ;;
esac
sdk=${ANDROID_HOME:-"${ANDROID_SDK_ROOT:-"$HOME/Library/Android/sdk"}"}
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to an Android NDK r29 installation}
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
if [ "$mode" = release ]; then
    : "${IRODORI_KEYSTORE:?Set IRODORI_KEYSTORE to the APK signing keystore}"
    : "${IRODORI_KEYSTORE_PASSWORD_FILE:?Set IRODORI_KEYSTORE_PASSWORD_FILE to a protected password file}"
    alias=${IRODORI_KEY_ALIAS:-irodori-android}
fi

mkdir -p build dist
# Fetch the pinned revision once. Build from its pristine tree plus the checked-in patch.
revision=$(cat native/upstream-revision)
if [ ! -d build/upstream/.git ]; then
    git init -q build/upstream
fi
if ! git -C build/upstream cat-file -e "$revision^{commit}" 2>/dev/null; then
    git -C build/upstream fetch -q --depth=1 https://github.com/nyosegawa/irodori-cpu.git "$revision"
fi
patch=$(git hash-object native/android.patch)
runtime="$root/build/runtime-$revision-$patch"
source="$runtime/source"
if [ ! -d "$source" ]; then
    mkdir -p "$runtime"
    stage=$(mktemp -d "$runtime/source.XXXXXX")
    trap 'rm -rf "$stage"' EXIT
    git -C build/upstream archive --output="$stage/upstream.tar" "$revision"
    mkdir "$stage/source"
    tar -xf "$stage/upstream.tar" -C "$stage/source"
    GIT_CEILING_DIRECTORIES="$stage" git -C "$stage/source" apply --allow-empty \
        --whitespace=error "$root/native/android.patch"
    test -f "$stage/source/src/kernels/neon.cpp"
    mv "$stage/source" "$source"
fi

native="$runtime/android-arm64"
cmake -S "$source" -B "$native" \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release -DIRODORI_OFFLINE=ON
cmake --build "$native" --parallel "${IRODORI_BUILD_JOBS:-4}" --target irodori-cpu kernels-check

package="$root/build/apk-$mode"
mkdir -p "$package/classes" "$package/dex" "$package/staging/lib/arm64-v8a"
javac --release 8 -encoding UTF-8 -classpath "$platform" -d "$package/classes" src/MainActivity.java
"$tools/d8" --min-api 28 --lib "$platform" --output "$package/dex" \
    "$package/classes"/io/github/afjk/irodori/*.class
set --
if [ "$mode" = debug ]; then
    set -- --debug-mode
fi
"$tools/aapt" package -f "$@" -M AndroidManifest.xml -I "$platform" -S res -A assets -F "$package/base.apk"
cp "$package/dex/classes.dex" "$package/staging/"
engine="$package/staging/lib/arm64-v8a/libirodori.so"
cp "$native/irodori-cpu" "$engine"
if [ "$mode" = release ]; then
    strip=$(sed -n 's/^CMAKE_STRIP:FILEPATH=//p' "$native/CMakeCache.txt")
    "$strip" --strip-unneeded "$engine"
fi
(cd "$package/staging" && zip -q -0 ../base.apk classes.dex lib/arm64-v8a/libirodori.so)
"$tools/zipalign" -f -P 16 4 "$package/base.apk" "$package/aligned.apk"

if [ "$mode" = debug ]; then
    IRODORI_KEYSTORE="$root/build/debug.keystore"
    IRODORI_KEYSTORE_PASSWORD_FILE="$root/build/debug-password"
    alias=androiddebugkey
    if [ ! -f "$IRODORI_KEYSTORE" ]; then
        keytool -genkeypair -keystore "$IRODORI_KEYSTORE" -storepass android \
            -alias "$alias" -dname 'CN=Irodori Local Development' \
            -keyalg RSA -keysize 2048 -validity 10000
    fi
    printf '%s\n' android > "$IRODORI_KEYSTORE_PASSWORD_FILE"
fi
apk="dist/irodori-android-$mode-arm64.apk"
"$tools/apksigner" sign --ks "$IRODORI_KEYSTORE" --ks-key-alias "$alias" \
    --ks-pass "file:$IRODORI_KEYSTORE_PASSWORD_FILE" --v4-signing-enabled false \
    --out "$apk" "$package/aligned.apk"
"$tools/zipalign" -c -P 16 4 "$apk"
"$tools/apksigner" verify "$apk"
printf '%s\n' "$apk"
