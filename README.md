# Daikin Live

Daikin Live is an Android app for signing in to a Daikin account and viewing the air-conditioning / heat-pump units linked to that account. It uses Daikin's Onecta authentication flow and keeps the login session available so you can reopen the app without signing in every time, with token refresh handled by the app.

## App artwork

The project icon artwork is available at [assets/daikin-live-icon.svg](assets/daikin-live-icon.svg). It uses a dark navy and teal palette to match the app's visual theme. The lettering is generic rather than a reproduction of Daikin's official logo.

## Build

The Android APK is built with GitHub Actions. The workflow expects the `DAIKIN_CLIENT_SECRET` repository secret to be configured in the repository's Actions secrets.

> **Security note:** The client secret is passed into the app at build time, so it can potentially be extracted from a distributed APK. A repository secret protects it from being committed in plain text, but does not make a secret embedded in a client app confidential.

## Acknowledgements

This project builds on the wider community's work to understand and integrate with Daikin Onecta. Thanks to the maintainers and contributors of these projects for sharing their research and implementations, which helped inform the authentication and API approach:

- [ThibautTrarbach/daikintomqtt](https://github.com/ThibautTrarbach/daikintomqtt) — includes a Daikin mobile configuration reference.
- [N3akta/onecta](https://github.com/N3akta/onecta)
- [Apollon77/daikin-controller-cloud](https://github.com/Apollon77/daikin-controller-cloud)
- [jwillemsen/daikin_onecta](https://github.com/jwillemsen/daikin_onecta)

These projects are independent community efforts. Daikin Live is not an official Daikin application. Daikin and Onecta are trademarks of their respective owners.
