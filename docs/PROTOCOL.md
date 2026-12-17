# SPH-10BT phone protocol ("Car Remote Protocol")

Notes from decompiling Smart Sync (package `jp.pioneer.carsync`, code in `jp.pioneer.carsync.infrastructure.crp`).
Not yet checked against real traffic from the stereo.

## Connection

- Bluetooth classic RFCOMM (serial).
- **The phone is the server.** It publishes the service record `CarRemoteProtocol` with UUID
  `87301616-C0F8-48BB-AA38-5D79FAF3DE92`, and the stereo connects to it.
- During setup, Smart Sync also connects to the stereo's own service UUID
  `88b78d2a-13ec-4dbc-bab8-15d3c46533db`, apparently to prompt the stereo to connect back.
- Smart Sync also supports USB and a TCP debug port (12399), not used here.

## Framing

```
9F 02  ID TYPE D0 DATA... CHECKSUM  9F 03
```

- `9F 02` starts a frame and `9F 03` ends it.
- Between those markers, every `9F` byte is sent twice (`9F 9F`).
- `CHECKSUM` = ID xor TYPE xor every data byte, D0 included.
- ID, TYPE and D0 together name the packet. Requests from the phone use D0 `0x80`+, and the replies to them
  use D0 `0xE0`+. Notifications use D0 `0x00`+, and acknowledgments use D0 `0xC0`+. A reply's ID is usually the
  request's ID + 1.
- Simple replies are `[D0, 01]` for OK or `[D0, 00]` for refused.

## Handshake (phone → stereo, each one waits for its reply)

| Step | Sent | Reply |
|---|---|---|
| Start auth | `00 00 [00]` | `01 00 [C0 01]` |
| Class ID | `00 01 [80]` | `01 01 [E0 class]` with class 0x10 = DEH, 0x11 = SPH, 0x20 = marine |
| Protocol version | `00 02 [80]` | `01 02 [E0 major (minor)]` |
| Agree version | `00 02 [00 major (minor)]`, minor only for 3.0 and newer | `01 02 [C0 01]` |
| End auth | `00 00 [01]` | `01 00 [C1 01]` |
| Start comm | `00 10 [00]` | `01 10 [C0 01]` |
| Start device spec | `00 11 [00]` | `01 11 [C0 01]` |
| Device spec | `02 00 [80]` | `03 00 [E0 ...]` |
| Device status | `10 00 [80]` | `11 00 [E0 ...]` |
| Model name | `02 01 [80]` | `03 01 [E0 dest charset text 00]` |
| Bluetooth address | `02 01 [81]` | `03 01 [E1 ...]` |
| Firmware (4.1 only) | `02 01 [83]` | `03 01 [E3 ...]` |
| End device spec | `00 11 [01]` | `01 11 [C1 01]` |
| Start phone spec | `00 12 [00]` | `01 12 [C0 01]` |
| Phone spec | `04 00 [00 01 00 00]` | `05 00 [C0 01]` |
| Phone status | `12 00 [00 status 00 00 00 00]` | `13 00 [C0 01]` |
| Time | `04 01 [00 h m s day month yearHi yearLo]` | `05 01 [C0 01]` |
| End phone spec | `00 12 [01]` | `01 12 [C1 01]` |
| End comm | `00 10 [01]` | `01 10 [C1 01]` |
| Start session | `00 20 [00]` | `01 20 [C0 01]` |

Versions Smart Sync accepts: 4.1, 4.0, 3.0, 2. If the stereo reports anything else, it uses 4.0.
Each request is tried 3 times, waiting 3 seconds for each try. If a reply is "refused", the phone sends
`00 30 [00 replyID replyTYPE]` and closes the connection.

There is no encryption or key exchange.

## Keeping the session alive

- The phone sends its status `12 00 [00 status 00 00 00 00]` every 5 seconds.
  The status byte is `shuffle<<5 | repeat<<3 | playback`.
- Smart Sync closes the connection if nothing arrives from the stereo for 15 seconds.
- `13 00 [80]` from the stereo asks for the phone's status. The phone answers `12 00 [E0 status ...]`.
- About 30 status notifications from the stereo must be acknowledged with `ID-1, TYPE, [D0+0xC0]`.
  For example, USB status `11 01 [12 ...]` is acknowledged with `10 01 [D2]`.
  The full list is in `PacketNames.ACKS`.
- `21 F0 [00 ..]` means the stereo is disconnecting. The phone acknowledges with `20 F0 [C0]`.

## Button events (stereo → phone, no reply needed)

| Packet | Meaning |
|---|---|
| `21 00 [01 code status]` | Control button. Codes: 0 Back, 1 Music, 2 Navi, 3 Phone, 5 Mail, 6 Voice, 7 App (status 1 = AV). Status 1 = long press. |
| `21 00 [00 action count]` | Knob. Actions: 0 push, 1 clockwise, 2 counter-clockwise. |
| `21 01 [00 code]` | Media. Codes: 0 play/pause, 1 play, 2 pause, 3 next, 4 previous, 5 fast-forward, 6 rewind, 7 repeat, 8 shuffle. |
| `21 02 [00 charset text 00]` | The stereo asks the phone to start an app. |

## Stereo state

- **Device spec reply** `03 00 [E0 ...]`: byte 3 is the longest text the display takes; bytes 4 and 5 are the
  supported sources. In byte 4, bit n means source n (0 radio ... 7 Bluetooth audio). In byte 5, bit n means
  source 8+n (8 phone, 9 off, 10 Pandora, 11 Spotify, 12 App, 13 iPod, 14 traffic).
- **Device status** `11 00 [E0 ...]` (reply) and `11 00 [00 ...]` (sent by the stereo on any change, no ack):
  byte 2 is the current source. Protocol 4.1 adds the volume (byte 24) and maximum volume (byte 23).
- Source codes: 0 radio, 1 DAB, 2 SiriusXM, 3 HD Radio, 4 CD, 5 USB, 6 AUX, 7 Bluetooth audio, 8 phone, 9 off,
  10 Pandora, 11 Spotify, 12 App, 13 iPod, 14 traffic info, 15 speech (TTS), 16 voice.

## Commands the phone sends

| Command | Packet | Notes |
|---|---|---|
| Switch source | `20 00 [01 source]` | |
| Song details | `32 00 [00 0C field text... 00]` | Field: 0 title, 1 artist, 2 album, 3 genre. UTF-8, cut to the display's length. Smart Sync sends these only while the source is App (12), and sends "APP" instead of the real details for other apps' music. |
| Track time | `32 00 [10 0C durHi durLo posHi posLo]` | Seconds. |
| New message | `20 00 [04]` | Protocol 4 and newer. |
| Reading aloud | `20 00 [03 1]` start, `20 00 [03 0]` finish | Protocol 4 and newer. The stereo switches to its speech source (15) while the phone speaks, then back. Smart Sync speaks with audio usage "assistant". |
| Phone call | `20 00 [07 ...]` | Not used. |

The full tables are in `PacketNames.java`, with about 250 outgoing and 230 incoming packet types. That includes
settings requests and changes for EQ, fader/balance, illumination color and more (`34 xx` / `22 xx`),
which are not used yet.
