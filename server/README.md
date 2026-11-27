# Beam server

A Cloudflare Worker that mints short-lived upload/download links against your
own R2 bucket. There's no Beam-operated service - this is the whole thing, and
you deploy your own copy.

How it works:

- The Android tool asks this worker for an upload slot (`POST /uploads`,
  authenticated with a shared secret you set). The worker hands back a
  presigned R2 PUT URL and a share link.
- The tool uploads the original photo/video straight to R2 using that URL -
  the worker's own compute never sees the bytes.
- Opening the share link (`GET /l/:token`) redirects to a freshly presigned
  GET URL, or `410` if it's past its expiry.
- An hourly cron sweeps the bucket and deletes anything expired, independent
  of whatever R2's own lifecycle rule (below) is doing. Two unrelated things
  have to fail for storage to pile up.

The expiry itself lives in the object's key (`<expires-at-epoch>-<random>`),
not a database - checking or sweeping a link only ever needs the key it's
already holding.

## 1. Create an R2 bucket and API token

1. In the Cloudflare dashboard: R2 → create a bucket (e.g. `light-beam-uploads`).
2. R2 → Manage API tokens → create a token with read/write access scoped to
   that bucket. Note the **Access Key ID**, **Secret Access Key**, and your
   **Account ID**.

## 2. Configure

Edit `wrangler.toml`:

- `PUBLIC_BASE_URL` - set this once you know your worker's URL (step 4), then
  redeploy.
- `R2_BUCKET_NAME` - matches the bucket you created.
- `DEFAULT_EXPIRY_HOURS` - how long a link lives before it's deleted. 24 is a
  reasonable default; this isn't currently adjustable per-upload from the
  tool.

Set secrets (never put these in `wrangler.toml`):

```bash
npx wrangler secret put UPLOAD_SECRET
npx wrangler secret put R2_ACCOUNT_ID
npx wrangler secret put R2_ACCESS_KEY_ID
npx wrangler secret put R2_SECRET_ACCESS_KEY
```

`UPLOAD_SECRET` is one you make up yourself - anything long and random. It's
the same value you'll put in the Android tool's `local.properties` as
`BEAM_UPLOAD_SECRET`. Without it, anyone who finds your worker's URL could
upload to your bucket; this is the only thing standing in the way of that.

## 3. Install and deploy

```bash
npm install
npm run deploy
```

Wrangler prints the worker's URL on first deploy. Put that in
`PUBLIC_BASE_URL` in `wrangler.toml` and `BEAM_SERVER_URL` in the Android
tool's `local.properties`, then `npm run deploy` again so share links point
at the right place.

## 4. Belt and suspenders

The hourly cron (already wired up in `wrangler.toml`) is the primary cleanup
path. As a second, independent safety net, add an R2 lifecycle rule in the
dashboard (R2 → your bucket → Settings → Object lifecycle rules) that deletes
everything after, say, 2 days - comfortably longer than `DEFAULT_EXPIRY_HOURS`,
so it only ever fires if the cron itself has been broken for a while.

## Costs

R2 has no egress fees, which is the thing that matters most here since every
link click is a download. 10 GB storage is free; past that it's about
$0.015/GB-month. Because links expire and get deleted, storage stays bounded
by recent upload volume, not something that accumulates over time - there's
no realistic way to "run out" of space under personal use.
