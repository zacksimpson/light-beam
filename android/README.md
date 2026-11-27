# Beam (Android)

A Light Phone III tool, built on [light-sdk](https://github.com/lightphone/light-sdk).
Pick a photo or video, send it to your own server, get back a link you can
text instead of the media itself - no MMS/SMS recompression.

This module never talks to anything but the server you configure. There's no
Beam-operated backend; see `../server` for the one piece you deploy yourself.

## Set up a light-sdk checkout

This tool isn't a standalone Gradle project - like every other Light SDK
tool, it only builds as a module included from a `light-sdk` checkout's
`settings.gradle.kts`. If you don't already have one:

```bash
git clone https://github.com/lightphone/light-sdk.git
```

Then add this to the bottom of `light-sdk/settings.gradle.kts` (adjust the
path to wherever you cloned this repo):

```kotlin
// local-only, do not commit: Beam
include(":beam")
project(":beam").projectDir = file("/path/to/light-beam/android")
```

## Configure your server

```bash
cp local.properties.example local.properties
```

Fill in `BEAM_SERVER_URL` and `BEAM_UPLOAD_SECRET` with the values from your
own deployment of `../server`. Left blank, the tool just reports it isn't
configured instead of trying to reach anyone's server. `local.properties` is
gitignored - nobody's values ever end up in this repo.

## Build and install

From the `light-sdk` checkout:

```bash
./gradlew :beam:assembleDebug
adb install -r beam/build/outputs/apk/debug/beam-debug.apk
```

As of this writing, LightOS can't yet install community tools through its own
seamless pipeline - ADB sideloading (above), or `./gradlew :beam:uploadTool`
over the Tool Manager's dev-mode wifi upload, are the ways to get it onto a
real Light Phone III. See the SDK's own README for current status.
