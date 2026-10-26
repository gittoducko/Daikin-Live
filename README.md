# Daikin Live

Daikin Live is an Android app for signing in to a Daikin account and viewing the air-conditioning / heat-pump units linked to that account. It uses Daikin's Onecta authentication flow and keeps the login session available so you can reopen the app without signing in every time, with token refresh handled by the app.

## App artwork

The project icon artwork is available at [assets/daikin-live-icon.svg](assets/daikin-live-icon.svg). It uses a dark navy and teal palette to match the app's visual theme. The lettering is generic rather than a reproduction of Daikin's official logo.

## Build

The Android APK is built with GitHub Actions. The workflow expects the `DAIKIN_CLIENT_SECRET` repository secret to be configured in the repository's Actions secrets.

> **Security note:** The client secret is passed into the app at build time, so it can potentially be extracted from a distributed APK. A repository secret protects it from being committed in plain text, but does not make a secret embedded in a client app confidential.

## Security and privacy

- **Credentials:** Your Daikin email and password are sent to Daikin's sign-in service. The app does not save your password, and clears the password field after a successful sign-in.
- **Local session storage:** Authentication tokens are saved on the device so the app can retain your session and refresh it when needed. They are stored using AndroidX EncryptedSharedPreferences, with its MasterKey backed by Android's Keystore.
- **App backups:** Android backup is disabled for the app, reducing the chance of its app data being included in device backups.
- **Network traffic:** Cleartext HTTP traffic is disabled. The app's configured authentication and API endpoints use HTTPS.
- **Limitations:** This does not guarantee absolute security. A rooted or otherwise compromised device may expose app data or active session tokens. The client secret used by the current build is embedded in the APK and may be recoverable by inspecting it; keeping it in a GitHub Actions secret prevents it being committed in plain text, but does not make it confidential once packaged in the app.

The app uses an unofficial Daikin mobile-app authentication flow and may stop working if Daikin changes its services. Daikin Live is not affiliated with or endorsed by Daikin.

## Acknowledgements

This project builds on the wider community's work to understand and integrate with Daikin Onecta. Thanks to the maintainers and contributors of these projects for sharing their research and implementations, which helped inform the authentication and API approach:

- [ThibautTrarbach/daikintomqtt](https://github.com/ThibautTrarbach/daikintomqtt) — includes a Daikin mobile configuration reference.
- [N3akta/onecta](https://github.com/N3akta/onecta)
- [Apollon77/daikin-controller-cloud](https://github.com/Apollon77/daikin-controller-cloud)
- [jwillemsen/daikin_onecta](https://github.com/jwillemsen/daikin_onecta)

These projects are independent community efforts. Daikin Live is not an official Daikin application. Daikin and Onecta are trademarks of their respective owners.
