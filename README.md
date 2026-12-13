# Steer

Steer is an independent Android app for compatible Ninebot scooters (G3 / F3 Pro).  
It shows turn-by-turn navigation prompts on the scooter display and shows basic ride telemetry on your phone.

> Unofficial third-party app. Not affiliated with or endorsed by Segway, Ninebot, Google, or any map provider.

## What it does

- Reads turn-by-turn navigation notifications from Google Maps (locally on device)
- Optional (off by default): show notification sender/app name or music title/artist on the scooter display when navigation is not active
- Sends navigation prompts to the scooter display over Bluetooth
- Shows live ride info on phone: speed, battery, estimated range
- Stores pairing/settings locally on the device
- Includes pairing key backup/import and a clear first-launch guide

## What it does not do

- No speed/region/power configuration changes
- No firmware changes
- No accounts, no ads, no analytics, no cloud upload

## Requirements

- Android 8.0+ (min SDK 26)
- Compatible scooter: Ninebot MAX G3 / F3 Pro (BLE)
- Google Maps installed for navigation

## Pairing note

During the first connection, the scooter may ask for confirmation.  
When Steer asks, press the scooter **Power** button once.

If you use the official Segway app after pairing with Steer, the scooter may ask to pair again later. To return to Steer: disconnect in the Segway app, open Steer, reconnect, and press Power once if asked.

## Privacy

See [PRIVACY.md](./PRIVACY.md).

## Build

```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew :app:assembleDebug
```

## Credits / licenses

Open-source components are used under their respective licenses (MIT/Apache).  
License notices are included in [`licenses/`](./licenses/).

## Distribution

- GitHub Releases: APK for manual install
- Play Store: planned (subject to Google Play review)

## Support

If Steer is useful, you can support development with a donation (link to add).

## Disclaimer

Trademarks belong to their respective owners.  
“Segway”, “Ninebot”, and “Google Maps” are used only to describe compatibility.
