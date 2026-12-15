# OpenPres Translation (Android)

Live translation of the service on phones: the app finds the OpenPres server on the Wi-Fi and
plays the language track chosen (Spanish for now), also with the screen off.

One of the OpenPres repositories: the server is [OpenPres](https://github.com/NathanDSanta/OpenPres)
(docs/TRANSLATION.md there explains how translation is set up).

## Using it

1. Get `OpenPres-Translation-X.Y.Z.apk` from the
   [latest release](https://github.com/NathanDSanta/OpenPres-T/releases/latest) and open it on
   the phone (Android 7 or newer; allow installing apps when Android asks).
2. Connect the phone to the same Wi-Fi as the OpenPres server and open the app. It lists the
   servers it finds (or type the server's address); the server used last opens by itself.
3. Tap **Escuchar: Español**. It keeps playing with the screen off; the notification has a
   **Stop** button, and the phone's volume buttons set the volume.

While the translation is off, the app says so and starts playing again by itself when it's
back. The app is in Spanish on Spanish phones and in English otherwise.

On the server: remote access on (Settings → Server & security), and the Spanish track on in
the Translation page. No password is needed to listen.

The app looks for a newer version when it opens: stable releases, and betas when the server
follows the beta program.

## Development

Kotlin, no libraries beyond Android's own, for Android 7 or newer. Work on a branch named
`feature/…`, `fix/…`, `docs/…`, `chore/…` or `ci/…`, and open the pull request into `develop`
with a title like `feat: …` or `fix: …`. The checks (lint and the unit tests) run on every pull
request; an APK is built only for releases. Betas and stable releases:
[docs/RELEASING.md](docs/RELEASING.md).

Screenshots for a pull request that changes the screens come from an Android 14 emulator with a
stand-in server: run the **Screenshots** workflow on its branch and add the pictures from the
run to the pull request (`.github/workflows/screenshots.yaml`, `scripts/screenshots/`).

A release build is signed with the key in `ANDROID_KEYSTORE_FILE` (with
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`) when that is set:
the release workflow takes them from the repository's secrets (`ANDROID_KEYSTORE` holds the
keystore in base64). Without it, the APK is signed with a throwaway key, and a new version can
only be installed after removing the old one.

## License

OpenPres Translation is free software, released under the GNU General Public License, version 3
or (at your option) any later version. The full text is in [LICENSE](LICENSE).

```text
OpenPres Translation: live translation of the service on phones.
Copyright (C) 2026  NathanDSanta

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

The Gradle wrapper (`gradlew`, `gradlew.bat` and `gradle/wrapper/`) is Gradle's and keeps its
own license, the Apache License 2.0.
