# Grand Central Arrivals

An Android TV app that turns a TV into a live subway arrivals board for Grand Central–42 St in New York.

It shows the next five trains on the 4, 5, 6, 7 and 42 St Shuttle, with minutes to arrival and clock time. A strip on the board rotates between the current weather at Grand Central and recent news headlines.

This is an unofficial hobby project. It is not affiliated with or endorsed by the MTA.

## Intended use

- A personal, always-on display at home or at a desk.
- A small example of an Android app built without Gradle or third-party libraries, including a minimal GTFS-Realtime parser.

It is not meant for safety-critical or commercial use. Arrival times come from a public feed and can be late, wrong or missing. Check official MTA sources before relying on them.

## How it works

- Arrivals refresh every 20 seconds while the board is visible. Press OK on the remote to refresh at once.
- Weather and headlines refresh about every 10 minutes. Only headlines from the last four hours are shown.
- The app keeps the screen on while it is open.
- It needs no account or API key, and it has no analytics.

| Data | Source |
|---|---|
| Train arrivals | [MTA GTFS-Realtime feed](https://www.mta.info/developers) |
| Weather | [Open-Meteo](https://open-meteo.com/) |
| Headlines | Google News RSS |

## Build it

You need Android 8.0 or later on the TV. The build script was written on macOS and expects:

- JDK 17
- Android SDK build-tools 34.0.0 and platform android-34

With Homebrew, that is:

```sh
brew install openjdk@17
brew install --cask android-commandlinetools
sdkmanager "build-tools;34.0.0" "platforms;android-34"
```

If your tools are elsewhere, set `JAVA_HOME` and `ANDROID_HOME`.

Create your own signing key once. Use the same password for the store and the key.

```sh
mkdir -p ~/.android-keystores
keytool -genkeypair -keystore ~/.android-keystores/nyc.keystore -alias gct \
  -keyalg RSA -keysize 2048 -validity 10000
```

Then build, with your keystore password in `KS_PASS`:

```sh
read -rs KS_PASS && export KS_PASS
./build.sh
```

The app is written to `build/GrandCentral.apk`. To use a different keystore, pass its path to `build.sh` and set `KS_ALIAS` if the alias is not `gct`. Keep the keystore, because updates must be signed with the same key.

## Install it on a TV

Turn on developer options and network debugging on the TV, then run:

```sh
adb connect <tv-ip>:5555
adb install -r build/GrandCentral.apk
```

## Change the station

The stop IDs are in `STOPS` in `MainActivity.java`. Route colors and destinations are in `Lines.java`, and the weather location is in `Extras.java`. Lines outside the numbered routes and the 42 St Shuttle use other MTA feeds, so the feed URL would also need to change.

## License

The code is released under the [MIT License](LICENSE). You can use, change and share it, including commercially, as long as you keep the copyright and license notice. It comes with no warranty.

The license covers this code only. MTA names, route symbols and data belong to the MTA. Weather and news content belong to their providers. Each source has its own terms, and some limit commercial use, so check them before using the app beyond personal use.
