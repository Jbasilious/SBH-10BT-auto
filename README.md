# SPH Buttons

An Android app that talks to a Pioneer SPH-10BT stereo in place of Smart Sync, built to work with
whatever apps you already use:

- The stereo's buttons (Navi, Music, Phone, Voice, Messages, Back, App, the knob) open the apps you choose.
- Any music or podcast app: the stereo's media buttons control it, and the stereo can show its song details.
- Any texting or chat app: new messages alert the stereo and can be read aloud through the car speakers.
- Google Assistant with the phone's microphone by default (stereo microphone optional).
- Connects automatically when the phone's Bluetooth connects to the stereo.
- A car screen in the spirit of Android Auto: navigation, now playing and messages at a glance, a rail of
  large buttons, voice replies through each messaging app's own reply action, favorite contacts, and
  your chosen car apps. A slim car bar stays on top of other apps (Maps, Spotify) while you drive.

Personal, unofficial project. Not affiliated with Pioneer. Contains no Pioneer code; the protocol notes
in `docs/PROTOCOL.md` were worked out from the Smart Sync app for compatibility with a stereo I own.

## Layout

- `app/src/main/java/app/sphbuttons/crp/`: the protocol (framing, handshake, keep-alive, events). Plain Java.
- `app/src/main/java/app/sphbuttons/`: the Android service, button actions and settings screen.
- `test/SimulatedStereoTest.java`: runs the protocol code against a simulated stereo on a computer.
- `app/src/test/`: Robolectric tests of the whole app (buttons, messages, music, car screen) against a
  simulated stereo, and renders of the car screen to `build/shots/`.
- Icons are from Google's Material icons (Apache License 2.0, see `docs/MATERIAL-ICONS-LICENSE.txt`).
- `docs/PROTOCOL.md`: what is known about the protocol.

## Build and test

```
# protocol code against a simulated stereo (plain Java, no Android needed)
javac -d build/test app/src/main/java/app/sphbuttons/crp/*.java test/SimulatedStereoTest.java
java -cp build/test SimulatedStereoTest

# the whole app against a simulated stereo over simulated Bluetooth (Robolectric), on Android 17
gradle testDebugUnitTest
# ... on Android 8, 9, 11, 12, 13, 15, 16 and 17
gradle testDebugUnitTest -Psdks=26,28,30,31,33,35,36,37
# ... on Android 14 (needs the older Robolectric)
gradle testDebugUnitTest -Psdks=34 -ProbolectricVersion=4.14.1

gradle assembleDebug   # needs the Android SDK (platform 34); APK in app/build/outputs/apk/debug/
```

All tests use a stereo simulated from Smart Sync's code, so they show the app follows Smart Sync's
behavior, not that a real stereo accepts it.
