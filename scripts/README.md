# Native engine build

Run `scripts/build-rdp-native.sh` with ANDROID_SDK_ROOT pointing to an SDK containing NDK 29.0.13113456 and CMake 3.22.1. Requires a full Perl installation for OpenSSL, make, pkg-config, git, and a C/C++ compiler. This initial device build targets armeabi-v7a.

The FreeRDP source revision is recorded in vendor/FREERDP_REVISION. Local changes: join its session thread before freeing the context; use the CMake 3.22-compatible copy_directory command for OpenH264. Upstream source and licenses are retained in vendor/FreeRDP. Its Android Java wrapper is replaced by the app's narrow JNI bridge; no upstream Java UI is copied.

After native compilation the script copies shared libraries to app/src/main/jniLibs/armeabi-v7a. Then run ./gradlew assembleDebug.
