# Beam server

A Cloudflare Worker that mints short-lived upload/download links against your
own R2 bucket. There's no Beam-operated service - this is the whole thing, and
you deploy your own copy.

## 1. Create an R2 bucket and API token

1. In the Cloudflare dashboard: R2 → create a bucket (e.g. `light-beam-uploads`).
2. R2 → Manage API tokens → create a token with read/write access scoped to
   that bucket. Note the **Access Key ID**, **Secret Access Key**, and your
   **Account ID**.

## 2. Configure

Edit `wrangler.toml`:

- `R2_BUCKET_NAME` - matches the bucket you created.
- `DEFAULT_EXPIRY_HOURS` - how long a new link lives before deletion (24 is
  reasonable). Only adjustable per-link afterward, from Active Links - not
  at upload time.

Set secrets (never put these in `wrangler.toml`):

```bash
npx wrangler secret put UPLOAD_SECRET
npx wrangler secret put R2_ACCOUNT_ID
npx wrangler secret put R2_ACCESS_KEY_ID
npx wrangler secret put R2_SECRET_ACCESS_KEY
```

`UPLOAD_SECRET` is one you make up - long and random. Use the same value as
`BEAM_UPLOAD_SECRET` in the Android tool's `local.properties`; it's the only
thing stopping anyone who finds your worker's URL from uploading to your
bucket.

## 3. Install and deploy

```bash
npm install
npm run deploy
```

The first deploy also creates a small Workers KV namespace for the `SETTINGS`
binding in `wrangler.toml` (the page title lives there). There's nothing to
set up by hand, and its id isn't in the config, so none of your cloud ids end
up in a repo. This needs the Wrangler 4 that `npm install` pulls in.

Wrangler prints the worker's URL on first deploy - put that in the Android
tool's `BEAM_SERVER_URL`. Share links are built from whatever address the app
called, so the worker has no base URL of its own to configure (older versions
had a `PUBLIC_BASE_URL` var, which is no longer read and can be deleted).

### Updating an existing deployment

Pull, run `npm install`, then `npm run deploy` again. If you deployed before
link previews existed:

- the deploy creates the KV namespace for the page title. Your old title
  (if it was ever set) was stored in the bucket and isn't carried over, so
  set it again from the app's Settings.
- `PUBLIC_BASE_URL` is no longer used, so share links are built from the
  address the app called. Delete the var from your own `wrangler.toml`.
- reinstall the Android tool too. Until you do, links still work and photos
  show a preview card using the original image, but videos have no preview.

## 4. Add a cleanup backstop

The hourly cron in `wrangler.toml` is the primary cleanup path. As a backstop,
add an R2 lifecycle rule (R2 → your bucket → Settings → Object lifecycle
rules) deleting everything after a couple days - well past
`DEFAULT_EXPIRY_HOURS`, so it only fires if the cron's been broken a while.
This also covers the preview files (under `p/`, see below), so a stray one
can't outlive it. It would also remove the page title setting, which lives in
the same bucket - just set it again from the app.

## How it works

- The Android tool asks this worker for an upload slot (`POST /uploads`,
  authenticated with a shared secret you set). The worker hands back a
  presigned R2 PUT URL and a share link.
- The tool uploads the original photo/video straight to R2 using that URL -
  the worker's own compute never sees the bytes.
- Opening the share link (`GET /l/:token`) serves a small page showing the
  media, how long it has left, and a download button, all backed by freshly
  presigned R2 GET URLs - or `410` if the link's already expired.
- Each link also gets a small preview jpeg (about 100 KB) stored at `p/<token>`,
  uploaded by the app right after the media. The link page points its
  `og:image` at `GET /l/:token/preview`, which is what makes messaging apps
  (Messages, Google Messages, etc.) show a card with a thumbnail when the link
  is texted. Links with no preview (made before this existed, or by a client
  that didn't send one) fall back to the original for photos, and to no image
  for videos.
- An hourly cron sweeps the bucket and deletes anything expired, independent
  of whatever R2's own lifecycle rule (above) is doing. Two unrelated things
  have to fail for storage to pile up.
- `POST /uploads` returns a second presigned URL, `previewUploadUrl`, for the
  preview. A client that ignores it just gets links without a preview image.
- `PUT /settings` (same shared secret) sets the title shown on every link's
  page - the Android tool's Settings screen calls this. Defaults to "Beam"
  if it's never been set. It's stored in Workers KV (the `SETTINGS` binding),
  not the bucket, on purpose: the hourly sweep and the lifecycle rule above
  both delete by age, and the title has to outlive them. Anything you add
  that cleans up the bucket won't touch it, but don't point such a cleanup at
  the KV namespace.

### Cleanup: every place the media goes, the preview goes too

The preview lives under its own key (`p/<token>`, no expiry in the name), so
it never matches the `<token>-` lookup that finds a link's media and changing
a link's expiry doesn't touch it. That means each code path that removes the
media has to remove the preview explicitly. If you add another one, do the same:

- the hourly sweep deletes the preview along with its expired media, and
  also deletes any preview with no live media next to it (an upload that died
  halfway, media deleted by hand). previews younger than an hour are left alone
  so an upload in flight isn't caught.
- `DELETE /uploads/:token` deletes both, even if the media is already gone.
- opening an expired link deletes both, same as the media always was.
- the lifecycle rule above is the backstop for all of it.

The expiry itself lives in the object's key (`<token>-<expires-at-epoch>`),
not a database - checking or sweeping a link only ever needs the key it's
already holding.

## Costs

R2 has no egress fees, which is the thing that matters most here since every
link click is a download. 10 GB storage is free; past that it's about
$0.015/GB-month. Because links expire and get deleted, storage stays bounded
by recent upload volume, not something that accumulates over time - there's
no realistic way to "run out" of space under personal use.
