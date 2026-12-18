# Beam

A tool for sending a photo or video from the Light Phone III as a temporary link, so the recipient gets the original quality instead of whatever MMS compression does to it.

This is a user-hosted source project, using a bring-your-own-server model. Everything about this is free.

![Hero](android/assets/images/beam.png)

## Features

* Pick any photo or video from your library and send it as a link instead of an MMS attachment
* Recipients receive the file in its original quality, with an ability to download to their device
* Links expire automatically (24 hours by default) and get swept from storage after
* Copy the link to your clipboard to paste into a text message
* Links show a thumbnail preview card when texted (Messages, Google Messages), for photos and videos
* No account, no shared backend, and your data never touches someone else's server

## Privacy

Beam sends only the photo / video you pick and the expiry you've set. It does not attach your name, account, or device identifier to an upload, and it strips EXIF/location and other embedded metadata from the file itself before it ever leaves your phone.

Network providers temporarily process your public IP through their own infrastructure, the same as any site running behind a CDN. (That's inherent to using any host at all)

A small, metadata-free thumbnail of the media is stored alongside it so messaging apps can show a preview card. It is deleted at the same time as the media.

The file is deleted once its link expires, swept hourly with a bucket-wide lifecycle rule as a second safety net. There's no backup copy anywhere.

> [!NOTE] 
> Anyone with the link can view, download, or redistribute it until it expires. Share links only with people you trust, and generally don't share things that are sensitive as links.

## Self-hosting

1. Deploy your own copy of the server, a Cloudflare Worker + R2 bucket (this is free) - see [`server/README.md`](server/README.md)
2. Build the Android tool against that server's URL and your own upload secret - see [`android/README.md`](android/README.md)
3. Sideload it onto your Light Phone III

## Support

If any of my tools have been useful to you, I'd love to hear from you! Feel free to reach out [here](mailto:zacksimpson24@gmail.com). Another way to support is to [consider sponsoring](https://github.com/sponsors/zacksimpson). Either way, it means a lot!

## Credits
* [The Light Phone](https://www.thelightphone.com) - for building a phone worth making tools for
* [Vorssaint](https://vorssaint.com/), a free open source Mac utility which gave me the idea for the shape of the tool
