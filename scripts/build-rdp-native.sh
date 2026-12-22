#!/usr/bin/env bash
set -euo pipefail
project_dir="$(cd "$(dirname "$0")/.." && pwd)"
sdk_dir="${ANDROID_SDK_ROOT:-/tmp/android-sdk}"
cmake_bin="$sdk_dir/cmake/3.22.1/bin/cmake"
build_dir="$project_dir/.native-build"
"$cmake_bin" -S "$project_dir/vendor/FreeRDP/client/Android/Studio/freeRDPCore/src/main/cpp" -B "$build_dir" -G Ninja \
 -DCMAKE_MAKE_PROGRAM="$sdk_dir/cmake/3.22.1/bin/ninja" \
 -DCMAKE_TOOLCHAIN_FILE="$sdk_dir/ndk/29.0.13113456/build/cmake/android.toolchain.cmake" \
 -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release \
 -DWITH_FFMPEG=OFF -DWITH_OPENH264=ON -DWITH_OPUS=OFF -DWITH_PNG=OFF -DWITH_JPEG=OFF -DWITH_WEBP=OFF -DWITH_CJSON=OFF
"$cmake_bin" --build "$build_dir" --parallel 4
mkdir -p "$project_dir/app/src/main/jniLibs/armeabi-v7a"
find "$project_dir/vendor/FreeRDP/client/Android/Studio/freeRDPCore/src/main/jniLibs/armeabi-v7a" -name '*.so' -exec cp '{}' "$project_dir/app/src/main/jniLibs/armeabi-v7a/" \;
cp "$build_dir/libfreerdp-android.so" "$project_dir/app/src/main/jniLibs/armeabi-v7a/"
