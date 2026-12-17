# SPH Buttons

An Android app that talks to a Pioneer SPH-10BT stereo in place of Smart Sync, built to work with
whatever apps you already use:

- The stereo's buttons (Navi, Music, Phone, Voice, Messages, Back, App, the knob) open the apps you choose.
- Any music or podcast app: the stereo's media buttons control it, and the stereo can show its song details.
- Any texting or chat app: new messages alert the stereo and can be read aloud through the car speakers.
- Google Assistant with the phone's microphone by default (stereo microphone optional).
- Connects automatically when the phone's Bluetooth connects to the stereo.

Personal, unofficial project. Not affiliated with Pioneer. Contains no Pioneer code; the protocol notes
in `docs/PROTOCOL.md` were worked out from the Smart Sync app for compatibility with a stereo I own.

## Layout

- `app/src/main/java/app/sphbuttons/crp/`: the protocol (framing, handshake, keep-alive, events). Plain Java.
- `app/src/main/java/app/sphbuttons/`: the Android service, button actions and settings screen.
- `test/SimulatedStereoTest.java`: runs the protocol code against a simulated stereo on a computer.
- `app/src/test/`: Robolectric tests of the whole app (buttons, messages, music) against a simulated stereo.
- `docs/PROTOCOL.md`: what is known about the protocol.

## Build and test

```
# protocol code against a simulated stereo (plain Java, no Android needed)
javac -d build/test app/src/main/java/app/sphbuttons/crp/*.java test/SimulatedStereoTest.java
java -cp build/test SimulatedStereoTest

# the whole app against a simulated stereo over simulated Bluetooth (Robolectric)
gradle testDebugUnitTest

gradle assembleDebug   # needs the Android SDK (platform 34); APK in app/build/outputs/apk/debug/
```

All tests use a stereo simulated from Smart Sync's code, so they show the app follows Smart Sync's
behavior, not that a real stereo accepts it.
