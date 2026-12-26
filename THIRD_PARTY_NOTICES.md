# Third-party software in TVComp

The app contains these libraries as compiled files in `app/src/main/jniLibs`. Each keeps its own licence.

| Library | Licence | Source and licence text |
|---|---|---|
| FreeRDP and WinPR | Apache License 2.0 | https://github.com/FreeRDP/FreeRDP |
| OpenSSL | Apache License 2.0 | https://github.com/openssl/openssl |
| OpenH264 | BSD 2-Clause, Copyright (c) 2013, Cisco Systems | https://github.com/cisco/openh264 |
| uriparser | BSD 3-Clause | https://github.com/uriparser/uriparser |

TVComp changes FreeRDP's Android bridge so that the session thread ends before its memory is freed. The
exact change and the versions built are in `.github/workflows/native-engine.yml`.
AndroidX and Kotlin libraries are used under the Apache License 2.0. Video credits: `MEDIA_ATTRIBUTION.md`.