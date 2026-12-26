# Installing HandMotion

HandMotion is a native Android app. It is not a website and it does not run inside a browser. The installable file is `HandMotion.apk`.

- Package: `ai.handmotion`
- Version: 1.0 (version code 1)
- Minimum Android: 8.0 (API 26)
- Target Android: 14 (API 34)
- Signed with the v1, v2, and v3 APK signature schemes

## Install on a phone

1. Copy `HandMotion.apk` onto the phone, or open this folder from Android Studio and use Run.
2. On the phone, open the APK. If Android says installation from this source is blocked, allow it for the app you opened the file with (Files, Chrome, or Drive) and come back.
3. Confirm the install. The launcher name is HandMotion.
4. Open it. Android asks for the camera. Recognition cannot work without it, and the app does not record until you start a take.
5. For home, back, recents, notifications, quick settings, and scrolling, open HandMotion, then Listening, then Enable accessibility actions, and turn on HandMotion in the system list. That service performs only the actions you assigned. It does not read other apps.
6. For brightness gestures, tap Allow brightness changes and grant the system-settings permission.

## Updating without losing your gestures

Your gestures, sequences, and assigned actions are stored in the app's private files, not in the APK. An update keeps them when both of these stay the same:

- the application id stays `ai.handmotion`
- the update is signed with the same key that signed the installed app

The public certificate is `keystore/release.crt`. The private key is not in this repository. Keep the key that signed `HandMotion.apk` if you need an update Android will treat as the same app.

Uninstalling the app deletes that private library. Export it first from Listening, and import it again after a reinstall.

## Building it yourself

Open the `handmotion-ai` directory in Android Studio and use Build > Generate Signed Bundle / APK. The module is `app`, the application id is `ai.handmotion`, and the release build type does not shrink code.

`tools/build_apk.py` reproduces the same signed APK where Android Studio is not available. It needs `javac`, an API 34 `android.jar`, `aapt2`, Node, and the `apk_sign_ts` package. Point it at them with `HANDMOTION_JAVAC`, `HANDMOTION_ANDROID_JAR`, `HANDMOTION_AAPT2`, and `HANDMOTION_NODE`. It signs with the key already in `keystore/` and will not create a new one.

## What was verified without a phone

The APK was checked structurally: it is a valid package, version 1.0, min SDK 26, target SDK 34, signed with v1, v2, and v3, with `HomeActivity` as the launcher, both services declared, the camera and accessibility permissions present, and `classes.dex` disassembled without errors. The recognition and library code was also run off-device. See `tools/test_logic.py`.

No physical Android device was available in the environment that produced this build, so the APK has not been launched on a handset here. That run is the step above.
