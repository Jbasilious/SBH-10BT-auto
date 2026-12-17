# First test with the real SPH-10BT

Everything so far was tested against a stereo simulated from Smart Sync's code. This checklist covers
what only the real stereo and phone can show. Do it parked. Afterwards: **Settings → Log → Save log to
Downloads**, and send the file with notes on anything that looked wrong.

## Before the car (5 minutes, at home)

1. Install the APK. If Android blocks it as being from an unverified developer, either use the
   "advanced flow" it offers, or install from a PC with `adb install sph-buttons-0.5.apk`.
2. Open SPH Buttons and work through **Setup**:
   - Nearby devices and notifications permission
   - Notification access. If the switch is greyed out, use the hint below it (Allow restricted settings).
   - Allow opening apps from the background
   - Keep running in the background
   - If Smart Sync is installed, disable or force-stop it
3. Optional: try the PC simulator (README, "Testing at home") to see the car screen react to buttons.

## In the car (parked)

| # | Do | Expect | Notes |
|---|---|---|---|
| 1 | Turn the car on | Within ~10 s: car screen opens, top bar shows the stereo's source | If not, tap Connect to stereo in settings |
| 2 | Press each button once: Navi, Music, Phone, Messages, Mic, Back, App | Each opens what the Button actions list says | Write down any that do nothing |
| 3 | Hold each button | The hold actions run | |
| 4 | Turn and push the knob with the car screen open | A white ring moves; push selects | |
| 5 | Play music in Spotify | Car screen shows the song; stereo moves to Bluetooth audio if it was on radio | |
| 6 | Switch the stereo to its App source | Stereo display shows the song title | |
| 7 | Stereo's next/previous | Track changes in Spotify | |
| 8 | Have someone text you | Message appears on the car screen; stereo shows its message alert | |
| 9 | Read it aloud (car screen or hold Messages) | Heard through the car speakers | |
| 10 | Reply by voice | Speak, check the confirmation, Send; the other person receives it | Note which mic was used (log) |
| 11 | Start navigation in Maps | Next turn appears on the car screen's navigation card | |
| 12 | Open Maps, then look at the screen edge | The car bar is there; its buttons work | |
| 13 | Turn the car off, wait a minute | Car screen closes, car bar disappears | |

## What the log answers

- Whether the stereo accepted the handshake, and its protocol version and model name
- Every button and knob message the stereo sent, and what the app did
- Whether the microphone link to the stereo opened (Bluetooth voice link lines)
- Whether Android refused audio focus for read-aloud
- Any crash, with details
