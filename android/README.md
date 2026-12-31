# Tournaments for Android

A native client for the [Tournaments](../README.md) app on any Nextcloud server. It needs Android 8.0 or later and, on the server, Nextcloud 35 with Tournaments 0.1.1 or later.

- Sign in through the browser (two-factor and single sign-on work); several accounts are supported.
- Everything the web app does: create and seed tournaments, enter results, follow brackets, schedules and standings, and share.
- Tournaments you have opened stay readable offline. Changing anything needs a connection.

## Build

You need JDK 17 or later and the Android SDK (set `ANDROID_HOME`, or open this folder in Android Studio).

```sh
./gradlew assembleDebug                      # app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintDebug        # tests run on the JVM, no device needed
./gradlew recordRoborazziDebug               # same tests, plus screenshots in app/build/outputs/roborazzi
```

`LiveServerTest` plays a whole tournament on a real server and deletes it afterwards. It is skipped unless these are set. The server needs at least two users:

```sh
TOURNAMENTS_TEST_SERVER=http://localhost:8080 TOURNAMENTS_TEST_USER=admin TOURNAMENTS_TEST_PASSWORD=… \
  ./gradlew testDebugUnitTest --tests '*LiveServerTest'
```

## Layout

In `app/src/main/java/io/github/mccarjac/tournaments/`:

- `api/`: client for the OCS API in `lib/Controller/ApiController.php`. The server works out brackets and standings; the app only draws them.
- `auth/`: Login Flow v2 and stored accounts. App passwords are encrypted with an Android Keystore key, never backed up, and revoked when signing out.
- `data/`: the last known copy of each tournament, on disk per account.
- `ui/`: Jetpack Compose screens. `BracketLayout.kt` arranges and labels matches the way `src/components/BracketView.vue` and `MatchCard.vue` do; keep them in step.

## Release

Raise `versionCode` and `versionName` in `app/build.gradle.kts`. Create `keystore.properties` in this folder (git ignores it, and keystores too), then run `./gradlew bundleRelease`:

```properties
storeFile=/path/to/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Keep the keystore safe: updates must be signed with the same key.

## Licence

AGPL-3.0-or-later. See [COPYING](../COPYING). Icons are from [Material Design Icons](https://pictogrammers.com/library/mdi/) (Apache 2.0).
