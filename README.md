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
- `app/src/main/java/app/sphbuttons/`: the Android service, button actions, music, messages and voice (Java),
  and the screens (Kotlin, Jetpack Compose, Material 3 Expressive):
  `MainActivity.kt` (settings), `CarActivity.kt` (car screen), `CarBar.kt` (floating toolbar over other apps).
- `app/src/main/java/app/sphbuttons/ui/`: theme (wallpaper colors on Android 12+), state bridge, shared pieces.
- `test/SimulatedStereoTest.java`: runs the protocol code against a simulated stereo on a computer.
- `app/src/test/`: Robolectric tests of the whole app (buttons, messages, music, car screen) against a
  simulated stereo, and renders of the car screen to `build/shots/`.
- Icons are from Google's Material icons (Apache License 2.0, see `docs/MATERIAL-ICONS-LICENSE.txt`).
- `docs/PROTOCOL.md`: what is known about the protocol.

## Design decisions

- **No driving lock-out.** Passengers use the car screen too, so nothing is limited while the car is
  moving (no shortened lists, hidden text or disabled buttons), even though the stereo reports the
  parking brake.
- **Phone microphone by default.** The stereo has no microphone connected; the stereo mic is an option.
- **Jetpack Compose with Material 3 Expressive** for every screen, with the phone's wallpaper colors.
  The car screen and car bar are always dark.

## Testing at home with the PC stereo simulator

`tools/stereo_sim.py` pretends to be the SPH-10BT over Wi-Fi (Python 3, nothing to install).

1. On the phone: SPH Buttons > Testing > turn on **Test stereo over Wi-Fi**. It shows the command to run.
2. On a PC on the same Wi-Fi: `python stereo_sim.py <phone's address>`
3. Type `help`. For example `navi`, `music hold`, `knob right 2`, `source app`, `next`, `mail hold`.
   The phone's replies (song details, message alerts, source switches) are printed.
4. Turn the switch off afterwards. It also turns off when the app stops, and a real stereo connecting
   takes over from the simulator.

## Build and test

```
# protocol code against a simulated stereo (plain Java, no Android needed)
# (the app tests below also fuzz the protocol code and run tools/stereo_sim.py over a real socket)
javac -d build/test app/src/main/java/app/sphbuttons/crp/*.java test/SimulatedStereoTest.java
java -cp build/test SimulatedStereoTest

# the whole app against a simulated stereo over simulated Bluetooth (Robolectric), on Android 17
./gradlew testDebugUnitTest
# ... on Android 8, 9, 11, 12, 13, 15, 16 and 17
./gradlew testDebugUnitTest -Psdks=26,28,30,31,33,35,36,37
# ... on Android 14 (needs the older Robolectric)
./gradlew testDebugUnitTest -Psdks=34 -ProbolectricVersion=4.17

./gradlew assembleRelease   # APK in app/build/outputs/apk/release/
```

The Gradle wrapper (`./gradlew`, or `gradlew.bat` on Windows) downloads the right Gradle by itself.
Needs JDK 17 or newer and the Android SDK with platform 37.1 (Android 17), which current Compose requires;
the app itself still runs on Android 8 and newer.

## Signing

Release builds are signed with a key kept outside the repository, in a folder next to it:

```
sph-buttons/                 this repository
sph-buttons-signing/         never committed; keep a backup
    sph-buttons-release.jks
    keystore.properties
```

Every update must be signed with the same key, or Android refuses to install it over the old version.
For GitHub Actions, add repository secrets `SPH_KEYSTORE_BASE64` (the .jks file, base64-encoded),
`SPH_KEYSTORE_PASSWORD`, `SPH_KEY_ALIAS` and `SPH_KEY_PASSWORD`; each push then builds a signed APK,
and pushing a tag such as `v0.5` publishes it on the Releases page.

All tests use a stereo simulated from Smart Sync's code, so they show the app follows Smart Sync's
behavior, not that a real stereo accepts it.
