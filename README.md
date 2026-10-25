# Daikin Live

Daikin Live is an Android app for signing in to a Daikin account and viewing the air-conditioning / heat-pump units linked to that account. It uses Daikin's Onecta authentication flow and keeps the login session available so you can reopen the app without signing in every time, with token refresh handled by the app.

## Build

The Android APK is built with GitHub Actions. The workflow expects the `DAIKIN_CLIENT_SECRET` repository secret to be configured in the repository's Actions secrets.

> **Security note:** The client secret is passed into the app at build time, so it can potentially be extracted from a distributed APK. A repository secret protects it from being committed in plain text, but does not make a secret embedded in a client app confidential.

## Acknowledgements

Thanks to the maintainers of [Daikin Onecta](https://github.com/Apollon77/daikin-control) for the existing work and reference that helped inform the mobile login / authentication approach used in this project.

This project is independent and is not an official Daikin application. Daikin and Onecta are trademarks of their respective owners.
