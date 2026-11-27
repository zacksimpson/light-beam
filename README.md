# Beam

Beam is a Light Phone III tool for sending a photo or video as a short-lived
link instead of over MMS/SMS, so the recipient gets the original quality
instead of whatever your carrier's compression did to it.

This is a self-hosted source project, not a universal download. Using it
means you will:

1. clone or fork this repository;
2. deploy your own copy of the server (a Cloudflare Worker + R2 bucket -
   see [`server/README.md`](server/README.md));
3. build the Android tool against that server's URL and your own upload
   secret (see [`android/README.md`](android/README.md)); and
4. sideload it onto your own Light Phone III.

There is no Beam-operated service anywhere. Nothing you send through a tool
built this way ever passes through anything I run or can see - every link
lives entirely in storage you control, under credentials only you hold.

## How it works

- Pick a photo or video on the phone. Beam streams the original bytes
  straight to a presigned upload URL your server hands it - never recompressed,
  never held in memory in full.
- Your server returns a share link with an expiry (24 hours by default).
  Anyone with the link can view it until then; after that it's deleted.
- Text the link instead of the media. It's plain text, so it goes through SMS
  untouched; the recipient gets the original file from your server, not a
  recompressed copy from the carrier.

## Repository layout

- [`android/`](android/) - the Light SDK tool itself.
- [`server/`](server/) - the Cloudflare Worker + R2 backend each operator
  deploys on their own.

## Why BYOS

Every operator deploys their own server with their own storage credentials.
I publish the shape of the thing; your data never touches anything of mine,
and I never have to hold, see, or be responsible for anyone else's photos or
videos. See each subdirectory's README for the one-time setup.
