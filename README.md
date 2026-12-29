# Herbcast 5.9.2 source

Android TV app: a phone remote served from the TV, a channel list, a player and a TV screen.
App id `fish.wonder.tvremote`, version code 29, min SDK 26, target SDK 28.

This is the 5.9.2 provider-preview source, based on the 5.9.1 app. The signed CI build includes the Xtream-compatible live-TV provider integration.

## Build

There is no Gradle in this project. One script, `03 Source code/build.sh`, calls the Android tools directly.

On Ubuntu 24.04:

```sh
sudo apt-get install openjdk-21-jdk-headless aapt dalvik-exchange zipalign apksigner android-sdk-platform-23
bash "03 Source code/build.sh"
```

The result is `03 Source code/out/Herbcast-unsigned.apk`. If the Android 23 platform is somewhere else, set `ANDROID_JAR` to its `android.jar`.

Build tools used for 5.9.2:

| Tool | Version |
|---|---|
| javac | 21.0.13 (compiles for Java 8) |
| aapt | 1:14~beta1-2build3 |
| dalvik-exchange | 10.0.0+r36-4 |
| zipalign | 1:10.0.0+r36-1ubuntu2 |
| apksigner | 31.0.2-1ubuntu1 |
| android-sdk-platform-23 | 6.0.1+r72-6ubuntu1 |

The app uses no third-party libraries. JSON support comes from Android itself.

## Sign

The key is not in this repository and must never be added. An update only installs over the old app if it is signed with the original key.

```sh
export HERBCAST_KEYSTORE=/path/to/sign.p12
read -rs HERBCAST_KEYSTORE_PASSWORD && export HERBCAST_KEYSTORE_PASSWORD
bash "03 Source code/build.sh"
```

The result is `03 Source code/out/Herbcast.apk`. Raise `versionCode` in `AndroidManifest.xml` for every release: Android refuses an older or equal number.

## IPTV provider support

The `feature/xtream-provider-support` branch adds a TV-side login for authorised Xtream-compatible IPTV providers. Open the **IPTV provider** control in the phone remote; the login screen opens on the TV so the provider username and password are not sent through the phone's local web interface.

The current scope is live TV categories and live streams, plus an automatically curated **Top Picks** row for recognised premium sports and movie networks such as Fox Sports and Showtime. When duplicate channel qualities exist, the shortlist prefers the best available quality. Provider data is encrypted on the TV with Android Keystore. The phone channel feed receives safe channel metadata, not credential-bearing stream URLs. The existing free M3U playlist feature remains separate.

Movies/VOD, series, catch-up, provider EPG and multiple saved provider profiles are not included in this first integration. Real-provider authentication and playback still need a provider account for final verification. See [XTREAM_PROVIDER_SUPPORT.md](03%20Source%20code/XTREAM_PROVIDER_SUPPORT.md) for the implementation and test scope.

The CI workflow builds and signs the APK, then installs it on an Android emulator and checks the app and provider setup screen launch. The TV's phone-remote address is served by the TV itself on the local network (port 8377) and is displayed as a QR code by Herbcast; it is not a permanent public cloud URL.
After the emulator smoke test passes, CI publishes the signed APK and `deploy/latest.json` on this branch. The TV updater reads that hosted manifest and downloads the matching APK from GitHub. This is the app-update address; the phone remote itself remains TV-local.

## Folders

- `03 Source code`: `core` is plain Java (web server, channels, playlists, guide, recorder, updater). `app` is the Android part (service, player, TV screen). `assets` holds the phone page (`index.html`), the TV screen (`tv.html`) and the channel list. `res` holds icons. `stub` holds one class that is newer than SDK 23. `test` runs the server on a desktop.
- `04 Channel list`: the script that makes the channel list. It also needs public lists that are not included.
- `05 Tests`: end-to-end tests against a stand-in TV.
- `06 Logo`: the logo and the scripts that draw it.
- `07 Filming and Android checks`: scripts that film the phone and TV together.

## Test

The tests expect the source at `/home/claude/tvapp` and the tests at `/home/claude/test`.

```sh
sudo apt-get install libandroid-json-java
pip install playwright websockets cryptography numpy opencv-python-headless pillow && playwright install chromium
mkdir -p "/home/claude" && ln -s "$PWD/03 Source code" /home/claude/tvapp && cp -r "05 Tests" /home/claude/test
cd /home/claude/tvapp && mkdir -p out/t8 && javac --release 8 -cp /usr/share/java/com.android.json.jar -d out/t8 core/fish/wonder/tvremote/*.java test/fish/wonder/tvremote/*.java
```

Pair the desktop server with the stand-in TV once, then run a test, for example `python3 e33.py` in `/home/claude/test`:

1. `echo yes > /tmp/allow; python3 mockadbd.py 5599`
2. `ADBPORT=5599 APPV=28 java -cp /home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar fish.wonder.tvremote.Desk jc13`
3. Open `http://localhost:8377`, press "Ask the TV", wait for the remote, then stop both programs.

Known fault: if the TV's debug bridge hangs, one press can be lost (`e25.py`, step 5).

## How it updates

The 5.9.2 app reads `deploy/latest.json` on the `feature/xtream-provider-support` branch of this repository, verifies the APK's SHA-256, then downloads and installs the file it names. CI publishes the signed APK after the emulator smoke test succeeds.

The first move from an already-installed 5.9.1 build must be installed manually because that older build still checks the previous `bloom-phone-test` update feed. Once 5.9.2 is installed, subsequent updates use this repository's hosted feed.
