# HandMotion AI

HandMotion does not ship a gesture vocabulary. You record a movement, three to five times, assign what it should do, and the phone answers to that. The line the app is built around: users do not learn how to control HandMotion. HandMotion learns how they want to control their phone.

## What you can do

- Record any one-handed movement against a live camera with the 21-point skeleton drawn on it.
- Assign an action: launch an installed app, play or pause, skip tracks, volume, brightness, the camera, home, back, recents, notifications, quick settings, scroll, settings pages, or the flashlight.
- Chain two or three of your own gestures into a sequence, with a time limit, a required hand, a confidence threshold, a repetition count, and a cancellation gesture.
- Keep everything in a library that survives a restart and a compatible update. Edit, duplicate, export, import, or delete.
- Test a gesture on fresh attempts before trusting it. The lab reports detection, false detections, and latency. It does not call a gesture perfect because the training takes look like themselves.

Recognition runs on the phone. Nothing recorded is uploaded.

## Project layout

```
app/                  Android application module
  src/main/java/ai/handmotion/
    vision/           camera, 21-point tracker, landmark geometry
    recognition/      samples, personal classifier, sequence matching
    data/             library, profiles, actions, sequences
    action/           executing actions, accessibility, background listening
    ui/               home, recording studio, sequences, testing lab, settings
  src/main/AndroidManifest.xml
HandMotion.apk   signed release APK
keystore/             the key an update must reuse
tools/                class-to-dex translator, APK build, offline tests
INSTALL.md            install and update steps
```

Open this directory in Android Studio. The module builds against SDK 34 and runs on Android 8.0 and newer. `INSTALL.md` covers installing the APK that is already in `dist/`.
