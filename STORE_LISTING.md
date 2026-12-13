# Play Store listing draft (safe wording)

## App name
Steer

## Short description
Turn-by-turn navigation and ride telemetry for compatible Ninebot G3 scooters.

## Full description (draft)
Steer is an independent app that shows turn-by-turn navigation prompts on compatible Ninebot G3 scooter displays and shows basic ride telemetry on your phone.

Features:
- Turn prompts from Google Maps notifications on the scooter display
- Speed, battery, and estimated range on your phone
- Manual reconnect and pairing key backup/import
- No scooter configuration changes (no speed/region/power settings)

Important:
- Steer is an unofficial third-party app.
- Not affiliated with or endorsed by Segway, Ninebot, Google, or any map provider.
- Trademarks belong to their respective owners.
- Google Maps is a separate app and must be installed and running navigation.

Permissions:
- Bluetooth: connect to the scooter.
- Notifications: read Google Maps navigation notifications locally on device. Optional display features (off by default) can also show sender/app name or music title/artist on the scooter display; no message content is read.
- Location: may be requested by Android for Bluetooth scanning on older versions.

Privacy:
- No account, no ads, no analytics.
- No personal data collected or shared.
- Notification content is processed on device.

## Notes for Play review
- Notification Listener is required because the core feature is displaying turn-by-turn navigation prompts from Google Maps on the scooter display.
- Optional features (off by default) can also display notification sender/app name or music title/artist on the scooter display only when navigation is not active. No message content is read or uploaded.
- The app reads notification/media metadata locally for display; it does not upload notification content.
