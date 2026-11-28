# Beam

A tool for sending a photo or video from the Light Phone III as a temporary link, so the recipient gets the original quality instead of whatever MMS compression does to it.

This is a user-hosted source project, using a bring-your-own-server model. 

## Features

* Pick any photo or video from your library and send it as a link instead of an MMS attachment
* Original file quality, streamed straight through and never recompressed
* Links expire automatically (24 hours by default) and get swept from storage after
* Copy the link to your clipboard to paste into a text message
* No account, no shared backend, and your data never touches someone else's server

## Privacy

Beam sends only the photo / video you pick and the expiry you've set. It does not attach your name, account, or device identifier to an upload.

The file is deleted once its link expires, swept hourly with a bucket-wide lifecycle rule as a second safety net. There's no backup copy anywhere.

Anyone with the link can view, download, or redistribute it until then. Share links only with people you trust, and generally don't share things as links that are sensitive.

Network providers temporarily process your public IP through their own infrastructure, the same as any site running behind a CDN. (That's inherent to using any host at all)

## Self-hosting

1. Deploy your own copy of the server, a Cloudflare Worker + R2 bucket - see [`server/README.md`](server/README.md)
2. Build the Android tool against that server's URL and your own upload secret - see [`android/README.md`](android/README.md)
3. Sideload it onto your Light Phone III

## Building

The tool lives in `android/` and builds inside a checkout of [light-sdk](https://github.com/lightphone/light-sdk). Add this to the end of the SDK's `settings.gradle.kts`:

```kotlin
include(":beam")
project(":beam").projectDir = file("/path/to/light-beam/android")
```

Then, from the SDK directory:

```
./gradlew :beam:assembleDebug
```

## Support

If any of my tools have been useful to you, I'd love to hear from you! Feel free to reach out [here](mailto:zacksimpson24@gmail.com). Another way to support is to [consider sponsoring](https://github.com/sponsors/zacksimpson). Either way, it means a lot!

## Credits
* [The Light Phone](https://www.thelightphone.com) - for building a phone worth making tools for
* [Vorssaint](https://vorssaint.com/), a free open source Mac utility which gave me the idea for the shape of the tool