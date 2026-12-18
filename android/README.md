# Beam (Android)

A Light Phone III tool, built on [light-sdk](https://github.com/lightphone/light-sdk).
Pick a photo or video, send it to your own server, get back a link you can
text instead of the media itself - no MMS/SMS recompression.

This module never talks to anything but the server you configure. There's no
Beam-operated backend; see `../server` for the one piece you deploy yourself.

## Set up a light-sdk checkout

Like every Light SDK tool, this one only builds as a module included from a
`light-sdk` checkout - it's not a standalone Gradle project.

Beam won't build against a regular upstream `light-sdk` checkout, though -
it depends on a few small SDK additions that only exist on the
`beam-media-additions` branch of this project's `light-sdk` fork. Clone
that branch specifically:

```bash
git clone --branch beam-media-additions https://github.com/zacksimpson/light-sdk.git light-sdk-beam
```

Add this to the bottom of `light-sdk-beam/settings.gradle.kts` (adjust the
path to wherever you cloned this repo; this line is local-only, not
committed to that branch):

```kotlin
// external tool module, not tracked by this repo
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

After a send, the tool also uploads a small thumbnail (a downscaled jpeg, or a
frame from a video) so the link shows a preview card when texted. It's
best-effort: if that upload fails the link still works, it just texts as a
plain URL. This needs the matching server version (`previewUploadUrl` in the
upload response), see `../server/README.md`.

## Build and install

The build itself runs from the `light-sdk-beam` checkout, since that's where
`gradlew` lives - but the module's `projectDir` points back at this repo, so
the APK lands here too, not under `light-sdk-beam`:

```bash
./gradlew :beam:assembleDebug
adb install -r /path/to/light-beam/android/build/outputs/apk/debug/beam-debug.apk
```

As of this writing, LightOS can't yet install community tools through its own
seamless pipeline - ADB sideloading (above), or `./gradlew :beam:uploadTool`
over the Tool Manager's dev-mode wifi upload, are the ways to get it onto a
real Light Phone III. See the SDK's own README for current status.

## Optional: color while Beam is open

LightOS keeps a systemwide grayscale filter on everywhere except Camera/Album.
Beam can turn color on for itself while it's in the foreground, but only with
a permission that isn't grantable through the normal install flow:

```bash
adb shell pm grant com.zacksimpson.beam android.permission.WRITE_SECURE_SETTINGS
```

Skip this and Beam just stays grayscale like any other tool - nothing else
about it depends on this permission.
