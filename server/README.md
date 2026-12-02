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

- `PUBLIC_BASE_URL` - set this once you know your worker's URL (step 3), then
  redeploy.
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

Wrangler prints the worker's URL on first deploy - put that in
`PUBLIC_BASE_URL` and the Android tool's `BEAM_SERVER_URL`, then deploy again
so share links point at the right place.

## 4. Add a cleanup backstop

The hourly cron in `wrangler.toml` is the primary cleanup path. As a backstop,
add an R2 lifecycle rule (R2 → your bucket → Settings → Object lifecycle
rules) deleting everything after a couple days - well past
`DEFAULT_EXPIRY_HOURS`, so it only fires if the cron's been broken a while.

## How it works

- The Android tool asks this worker for an upload slot (`POST /uploads`,
  authenticated with a shared secret you set). The worker hands back a
  presigned R2 PUT URL and a share link.
- The tool uploads the original photo/video straight to R2 using that URL -
  the worker's own compute never sees the bytes.
- Opening the share link (`GET /l/:token`) serves a small page showing the
  media, how long it has left, and a download button, all backed by freshly
  presigned R2 GET URLs - or `410` if the link's already expired.
- An hourly cron sweeps the bucket and deletes anything expired, independent
  of whatever R2's own lifecycle rule (above) is doing. Two unrelated things
  have to fail for storage to pile up.
- `PUT /settings` (same shared secret) sets the title shown on every link's
  page - the Android tool's Settings screen calls this. Defaults to "Beam"
  if it's never been set.

The expiry itself lives in the object's key (`<token>-<expires-at-epoch>`),
not a database - checking or sweeping a link only ever needs the key it's
already holding.

## Costs

R2 has no egress fees, which is the thing that matters most here since every
link click is a download. 10 GB storage is free; past that it's about
$0.015/GB-month. Because links expire and get deleted, storage stays bounded
by recent upload volume, not something that accumulates over time - there's
no realistic way to "run out" of space under personal use.
