# Pulse

Pulse is an unofficial Android messenger made from [Signal](https://github.com/signalapp/Signal-Android), with another look. It uses the Signal network, so you talk to the people you know from Signal.

**Pulse is not made, approved or supported by Signal.** Signal is a trademark of the Signal Technology Foundation. Please do not send them reports about Pulse. If you want the safest and best supported choice, use the [official app](https://signal.org/install).

## What is different

Only the looks, and how the app updates. Encryption and messaging are Signal's own code, unchanged.

- A calm, neutral design with frosted floating bars, and its own typeface
- A theme editor: twelve premade themes, a pure black one among them, Android's own Material colors, and themes you make yourself
- Its own name and icon, so it installs next to the official app
- Updates that come from this page, checked for in the app

## Download

Get the `.apk` file from the [latest release](https://github.com/lorenzo-ulter/pulse/releases/latest). It is for phones with a 64-bit ARM processor, which nearly all recent ones have. After that, Pulse finds its updates by itself: Settings → App updates.

Good to know before you start:

- Registering your number in Pulse logs you out of the official app. Linking Pulse to your account as a second device does not.
- Like every version of Signal, each release stops working after a few months. Keep it up to date.
- Security fixes reach Pulse later than the official app.

## Building it

```
./gradlew :Signal-Android:assemblePlayProdPulse
```

Without a signing key in `../pulse-signing`, the result is not signed. `pulse/release.sh` makes a release.

## Cryptography Notice

This distribution includes cryptographic software. The country in which you currently reside may have restrictions on the import, possession, use, and/or re-export to another country, of encryption software.
BEFORE using any encryption software, please check your country's laws, regulations and policies concerning the import, possession, or use, and re-export of encryption software, to see if this is permitted.
See <http://www.wassenaar.org/> for more information.

The U.S. Government Department of Commerce, Bureau of Industry and Security (BIS), has classified this software as Export Commodity Control Number (ECCN) 5D002.C.1, which includes information security software using or performing cryptographic functions with asymmetric algorithms.
The form and manner of this distribution makes it eligible for export under the License Exception ENC Technology Software Unrestricted (TSU) exception (see the BIS Export Administration Regulations, Section 740.13) for both object code and source code.

## License

Copyright 2013 Signal Messenger, LLC. The changes for Pulse were made from December 2026 on, and are listed in this repository's history.

Licensed under the GNU AGPLv3: https://www.gnu.org/licenses/agpl-3.0.html
