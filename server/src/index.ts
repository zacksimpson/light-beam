import { AwsClient } from "aws4fetch";

export interface Env {
  BUCKET: R2Bucket;
  UPLOAD_SECRET: string;
  R2_ACCOUNT_ID: string;
  R2_ACCESS_KEY_ID: string;
  R2_SECRET_ACCESS_KEY: string;
  R2_BUCKET_NAME: string;
  DEFAULT_EXPIRY_HOURS?: string;
}

// how long the presigned URLs themselves are valid for - not the link's own
// expiry, just the window to actually use that one signed request.
const UPLOAD_URL_TTL_SECONDS = 15 * 60;
const DOWNLOAD_URL_TTL_SECONDS = 5 * 60;

// generous ceiling, not a product decision - just somewhere to stop a
// runaway/garbage request before it reaches R2.
const MAX_UPLOAD_BYTES = 500 * 1024 * 1024;
const MAX_EXPIRY_HOURS = 24 * 30;

// a link's public token never changes once created. its R2 object key is
// `${token}-${expiresAt}`, so adjusting expiry is a cheap server-side copy to
// a new key under the same token prefix, not a new link - whoever already has
// the share URL keeps using the same one.
const TOKEN_HEX_CHARS = 24;
const LINK_PATTERN = new RegExp(`^/l/([0-9a-f]{${TOKEN_HEX_CHARS}})$`);
const RAW_PATTERN = new RegExp(`^/l/([0-9a-f]{${TOKEN_HEX_CHARS}})/raw$`);
const PREVIEW_PATTERN = new RegExp(`^/l/([0-9a-f]{${TOKEN_HEX_CHARS}})/preview$`);
const UPLOAD_ITEM_PATTERN = new RegExp(`^/uploads/([0-9a-f]{${TOKEN_HEX_CHARS}})$`);

// small jpeg the app uploads next to the media, used as the og:image so texting
// a link shows a card. keyed by token alone (no expiry in the name) so it
// never matches the `${token}-` prefix lookup or parseKey(), and adjusting a
// link's expiry doesn't touch it. every path that deletes the media must also
// delete this: the hourly sweep, manual delete, and opening an expired link.
const PREVIEW_KEY_PREFIX = "p/";
// a preview with no media next to it is an orphan (upload died halfway, media
// deleted by hand). only swept once it's this old so an upload in flight is safe.
const ORPHAN_PREVIEW_GRACE_MS = 60 * 60 * 1000;

// one settings object for the whole deployment, not per-link - the same title
// goes on every page. "_settings" can't collide with a real upload key since
// those are always `${token}-${expiresAt}` and parseKey() already skips
// anything without a dash.
const SETTINGS_KEY = "_settings";
const DEFAULT_PAGE_TITLE = "Beam";
const MAX_PAGE_TITLE_LENGTH = 100;

// same glyph as the SDK's own LightIcons.MEDIA (sdk/ui/.../ic_media_white.xml) - a photo
// frame, ported from its Android vector drawable paths to SVG (same path-data grammar).
// black square behind it since the icon itself is pure white strokes/fill.
const FAVICON_SVG = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 39 39">
<rect width="39" height="39" fill="#000"/>
<g transform="translate(5.85,5.85) scale(0.7)">
<path d="M37.5,37.5H1.5V1.5h36Z" fill="none" stroke="#fff" stroke-width="3" stroke-linejoin="round"/>
<path d="M1.5,33.5l10,-10 4,4 10,10" fill="none" stroke="#fff" stroke-width="3" stroke-linejoin="round"/>
<path d="M37.5,29.5l-12,-12 -11,11" fill="none" stroke="#fff" stroke-width="3" stroke-linejoin="round"/>
<path d="M14,12m-2.5,0a2.5,2.5 0,1 1,5 0a2.5,2.5 0,1 1,-5 0" fill="#fff"/>
</g>
</svg>`;

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === "/uploads") {
      if (request.method === "POST") return handleCreateUpload(request, env);
      if (request.method === "GET") return handleListUploads(request, env);
    }

    if (url.pathname === "/settings" && request.method === "PUT") {
      return handlePutSettings(request, env);
    }

    if (url.pathname === "/favicon.svg" && request.method === "GET") {
      return new Response(FAVICON_SVG, {
        headers: { "content-type": "image/svg+xml", "cache-control": "public, max-age=86400" },
      });
    }

    const itemMatch = url.pathname.match(UPLOAD_ITEM_PATTERN);
    if (itemMatch) {
      if (request.method === "DELETE") return handleDeleteUpload(itemMatch[1], request, env);
      if (request.method === "PATCH") return handleAdjustExpiry(itemMatch[1], request, env);
    }

    const previewMatch = url.pathname.match(PREVIEW_PATTERN);
    if (request.method === "GET" && previewMatch) {
      return handlePreview(previewMatch[1], env);
    }

    const rawMatch = url.pathname.match(RAW_PATTERN);
    if (request.method === "GET" && rawMatch) {
      return handleRaw(rawMatch[1], env);
    }

    const linkMatch = url.pathname.match(LINK_PATTERN);
    if (request.method === "GET" && linkMatch) {
      return handleLink(linkMatch[1], url.origin, env);
    }

    return new Response("not found", { status: 404 });
  },

  async scheduled(_event: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(sweepExpired(env));
  },
};

function requireAuth(request: Request, env: Env): Response | null {
  if (request.headers.get("Authorization") !== `Bearer ${env.UPLOAD_SECRET}`) {
    return new Response("unauthorized", { status: 401 });
  }
  return null;
}

async function handleCreateUpload(request: Request, env: Env): Promise<Response> {
  const authError = requireAuth(request, env);
  if (authError) return authError;

  let body: { kind?: string; sizeBytes?: number };
  try {
    body = await request.json();
  } catch {
    return new Response("bad request", { status: 400 });
  }

  const sizeBytes = body.sizeBytes;
  if (typeof sizeBytes !== "number" || sizeBytes <= 0 || sizeBytes > MAX_UPLOAD_BYTES) {
    return new Response("invalid size", { status: 400 });
  }

  const expiryHours = Number(env.DEFAULT_EXPIRY_HOURS ?? "24");
  const expiresAtEpochSeconds = Math.floor(Date.now() / 1000) + Math.round(expiryHours * 3600);
  const token = randomToken();
  const key = objectKey(token, expiresAtEpochSeconds);

  const uploadUrl = await presign(env, "PUT", key, UPLOAD_URL_TTL_SECONDS);
  const previewUploadUrl = await presign(env, "PUT", previewKey(token), UPLOAD_URL_TTL_SECONDS);
  const shareUrl = `${new URL(request.url).origin}/l/${token}`;

  return Response.json({ uploadUrl, previewUploadUrl, shareUrl, expiresAtEpochSeconds, token });
}

async function handleLink(token: string, origin: string, env: Env): Promise<Response> {
  const found = await findByToken(env, token);
  const now = Math.floor(Date.now() / 1000);
  if (!found || now >= found.expiresAtEpochSeconds) {
    if (found) await env.BUCKET.delete([found.key, previewKey(token)]).catch(() => {});
    return new Response("this link has expired", { status: 410 });
  }

  const head = await env.BUCKET.head(found.key);
  const contentType = head?.httpMetadata?.contentType ?? "application/octet-stream";
  const isVideo = contentType.startsWith("video/");
  const filename = `beam.${isVideo ? "mp4" : "jpg"}`;

  const viewUrl = await presign(env, "GET", found.key, DOWNLOAD_URL_TTL_SECONDS);
  const downloadUrl = await presign(env, "GET", found.key, DOWNLOAD_URL_TTL_SECONDS, {
    "response-content-disposition": `attachment; filename="${filename}"`,
  });
  const settings = await readSettings(env);

  // old links and non-app uploads have no preview object. photos still get a
  // preview (handlePreview falls back to the original), videos just have none.
  const hasPreview = !!(await env.BUCKET.head(previewKey(token)));
  const previewUrl = hasPreview || !isVideo ? `${origin}/l/${token}/preview` : null;

  return new Response(
    renderLinkPage({
      token,
      pageUrl: `${origin}/l/${token}`,
      previewUrl,
      viewUrl,
      downloadUrl,
      isVideo,
      contentType,
      filename,
      expiresAtEpochSeconds: found.expiresAtEpochSeconds,
      pageTitle: settings.pageTitle?.trim() || DEFAULT_PAGE_TITLE,
    }),
    { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } },
  );
}

interface Settings {
  pageTitle?: string;
}

async function readSettings(env: Env): Promise<Settings> {
  const object = await env.BUCKET.get(SETTINGS_KEY);
  if (!object) return {};
  try {
    return await object.json();
  } catch {
    return {};
  }
}

async function handlePutSettings(request: Request, env: Env): Promise<Response> {
  const authError = requireAuth(request, env);
  if (authError) return authError;

  let body: { pageTitle?: string };
  try {
    body = await request.json();
  } catch {
    return new Response("bad request", { status: 400 });
  }

  const pageTitle = body.pageTitle;
  if (typeof pageTitle !== "string" || pageTitle.length === 0 || pageTitle.length > MAX_PAGE_TITLE_LENGTH) {
    return new Response("invalid pageTitle", { status: 400 });
  }

  await env.BUCKET.put(SETTINGS_KEY, JSON.stringify({ pageTitle } satisfies Settings));
  return new Response(null, { status: 204 });
}

// stable, unauthenticated url for the og:image. serves the small uploaded
// preview, or the original photo if there isn't one. messaging apps fetch this
// on their own schedule, so it can't be a presigned url (those die in minutes).
async function handlePreview(token: string, env: Env): Promise<Response> {
  const found = await findByToken(env, token);
  const now = Math.floor(Date.now() / 1000);
  if (!found || now >= found.expiresAtEpochSeconds) {
    return new Response("this link has expired", { status: 410 });
  }

  const preview = await env.BUCKET.get(previewKey(token));
  if (preview) {
    return new Response(preview.body, {
      headers: { "content-type": "image/jpeg", "cache-control": "public, max-age=300" },
    });
  }

  const original = await env.BUCKET.get(found.key);
  const contentType = original?.httpMetadata?.contentType ?? "";
  if (!original || !contentType.startsWith("image/")) return new Response("not found", { status: 404 });
  return new Response(original.body, {
    headers: { "content-type": contentType, "cache-control": "public, max-age=300" },
  });
}

// same-origin copy of the object, used by the share-sheet save flow on the
// link page - a fetch() against the presigned R2 url would need CORS headers
// R2 doesn't send, but the worker's own binding has no such restriction.
async function handleRaw(token: string, env: Env): Promise<Response> {
  const found = await findByToken(env, token);
  const now = Math.floor(Date.now() / 1000);
  if (!found || now >= found.expiresAtEpochSeconds) {
    return new Response("this link has expired", { status: 410 });
  }

  const object = await env.BUCKET.get(found.key);
  if (!object) return new Response("not found", { status: 404 });

  return new Response(object.body, {
    headers: {
      "content-type": object.httpMetadata?.contentType ?? "application/octet-stream",
      "cache-control": "no-store",
    },
  });
}

function renderLinkPage(opts: {
  token: string;
  pageUrl: string;
  previewUrl: string | null;
  viewUrl: string;
  downloadUrl: string;
  isVideo: boolean;
  contentType: string;
  filename: string;
  expiresAtEpochSeconds: number;
  pageTitle: string;
}): string {
  const media = opts.isVideo
    ? `<video src="${opts.viewUrl}" controls playsinline></video>`
    : `<img src="${opts.viewUrl}" alt="">`;
  const title = escapeHtml(opts.pageTitle);

  return `<!doctype html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title}</title>
<meta property="og:title" content="${title}">
<meta property="og:type" content="website">
<meta property="og:url" content="${opts.pageUrl}">
<meta property="og:description" content="${opts.isVideo ? "Video" : "Photo"} shared with Beam. Open to view and download the original.">
${opts.previewUrl ? `<meta property="og:image" content="${opts.previewUrl}">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:image" content="${opts.previewUrl}">` : `<meta name="twitter:card" content="summary">`}
<link rel="icon" type="image/svg+xml" href="/favicon.svg">
<style>
  :root {
    color-scheme: dark light;
    --bg: #000;
    --fg: #fff;
    --fg-secondary: #bbb;
  }
  @media (prefers-color-scheme: light) {
    :root { --bg: #fff; --fg: #000; --fg-secondary: #666; }
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    height: 100vh;
    height: 100dvh;
    overflow: hidden;
    display: flex;
    flex-direction: column;
    background: var(--bg);
    color: var(--fg);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
  }
  .content {
    flex: 1;
    min-height: 0;
    width: 100%;
    max-width: 640px;
    margin: 0 auto;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 0 16px;
    overflow: hidden;
  }
  /* body is exactly viewport height so media shrinks to fit instead of pushing expiry and download off screen */
  img, video { max-width: 100%; max-height: 100%; min-height: 0; object-fit: contain; }
  .expiry {
    flex: 0 0 auto;
    padding: 16px 16px 0;
    text-align: center;
    font-size: 15px;
    letter-spacing: 0.03em;
    color: var(--fg-secondary);
  }
  .bottombar {
    flex: 0 0 auto;
    display: block;
    width: 100%;
    border: none;
    background: none;
    appearance: none;
    text-align: center;
    padding: 28px 16px;
    color: inherit;
    font: inherit;
    text-decoration: none;
    text-transform: uppercase;
    letter-spacing: 0.15em;
    font-weight: 500;
    font-size: 19px;
    cursor: pointer;
  }
  .bottombar:active { opacity: 0.6; }
</style>
</head>
<body>
  <div class="content">${media}</div>
  <div class="expiry">${formatExpiry(opts.expiresAtEpochSeconds)}</div>
  <button class="bottombar" id="downloadBtn">Download</button>
<script>
(function () {
  var rawUrl = ${JSON.stringify(`/l/${opts.token}/raw`)};
  var fallbackUrl = ${JSON.stringify(opts.downloadUrl)};
  var filename = ${JSON.stringify(opts.filename)};
  var mime = ${JSON.stringify(opts.contentType)};

  // macOS Safari also implements canShare({files}), so that alone isn't a
  // reliable "is this a phone" check - the share sheet there just opens
  // AirDrop/Mail, which is worse than a plain download. Gate on touch too.
  var isMobile = /iPhone|iPad|iPod|Android/i.test(navigator.userAgent) ||
    (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);

  document.getElementById("downloadBtn").addEventListener("click", function () {
    fetch(rawUrl)
      .then(function (resp) { return resp.blob(); })
      .then(function (blob) {
        var file = new File([blob], filename, { type: mime });
        if (isMobile && navigator.canShare && navigator.canShare({ files: [file] })) {
          return navigator.share({ files: [file] }).catch(function () {});
        }
        var blobUrl = URL.createObjectURL(blob);
        var a = document.createElement("a");
        a.href = blobUrl;
        a.download = filename;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(function () { URL.revokeObjectURL(blobUrl); }, 60000);
      })
      .catch(function () {
        window.location.href = fallbackUrl;
      });
  });
})();
</script>
</body>
</html>`;
}

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function formatExpiry(expiresAtEpochSeconds: number): string {
  const remainingSeconds = expiresAtEpochSeconds - Math.floor(Date.now() / 1000);
  if (remainingSeconds <= 0) return "Expired";
  const totalMinutes = Math.floor(remainingSeconds / 60);
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  return hours > 0 ? `Expires in ${hours}h ${minutes}m` : `Expires in ${minutes}m`;
}

async function handleListUploads(request: Request, env: Env): Promise<Response> {
  const authError = requireAuth(request, env);
  if (authError) return authError;

  const now = Math.floor(Date.now() / 1000);
  const uploads: Array<{
    token: string;
    sizeBytes: number;
    expiresAtEpochSeconds: number;
    shareUrl: string;
  }> = [];

  let cursor: string | undefined;
  do {
    const listed = await env.BUCKET.list({ cursor, limit: 1000 });
    for (const object of listed.objects) {
      const parsed = parseKey(object.key);
      if (!parsed || now >= parsed.expiresAtEpochSeconds) continue;
      uploads.push({
        token: parsed.token,
        sizeBytes: object.size,
        expiresAtEpochSeconds: parsed.expiresAtEpochSeconds,
        shareUrl: `${new URL(request.url).origin}/l/${parsed.token}`,
      });
    }
    cursor = listed.truncated ? listed.cursor : undefined;
  } while (cursor);

  uploads.sort((a, b) => a.expiresAtEpochSeconds - b.expiresAtEpochSeconds);
  return Response.json({ uploads });
}

async function handleDeleteUpload(token: string, request: Request, env: Env): Promise<Response> {
  const authError = requireAuth(request, env);
  if (authError) return authError;

  const found = await findByToken(env, token);
  // preview goes either way, so a stray one never outlives a deleted link
  await env.BUCKET.delete(previewKey(token));
  if (!found) return new Response("not found", { status: 404 });
  await env.BUCKET.delete(found.key);
  return new Response(null, { status: 204 });
}

async function handleAdjustExpiry(token: string, request: Request, env: Env): Promise<Response> {
  const authError = requireAuth(request, env);
  if (authError) return authError;

  let body: { expiresInHours?: number };
  try {
    body = await request.json();
  } catch {
    return new Response("bad request", { status: 400 });
  }

  const expiresInHours = body.expiresInHours;
  if (typeof expiresInHours !== "number" || expiresInHours <= 0 || expiresInHours > MAX_EXPIRY_HOURS) {
    return new Response("invalid expiresInHours", { status: 400 });
  }

  const found = await findByToken(env, token);
  if (!found) return new Response("not found", { status: 404 });

  const object = await env.BUCKET.get(found.key);
  if (!object) return new Response("not found", { status: 404 });

  const expiresAtEpochSeconds = Math.floor(Date.now() / 1000) + Math.round(expiresInHours * 3600);
  const newKey = objectKey(token, expiresAtEpochSeconds);

  // same bytes, same token, new key suffix - a server-side copy, the client
  // never re-uploads anything just to push a link's expiry out (or in).
  await env.BUCKET.put(newKey, object.body, { httpMetadata: object.httpMetadata });
  if (newKey !== found.key) {
    await env.BUCKET.delete(found.key);
  }

  return Response.json({ expiresAtEpochSeconds });
}

async function sweepExpired(env: Env): Promise<void> {
  const now = Math.floor(Date.now() / 1000);
  const liveTokens = new Set<string>();
  const previews: Array<{ key: string; token: string; uploaded: Date }> = [];
  let cursor: string | undefined;
  do {
    const listed = await env.BUCKET.list({ cursor, limit: 1000 });
    for (const object of listed.objects) {
      if (object.key.startsWith(PREVIEW_KEY_PREFIX)) {
        previews.push({
          key: object.key,
          token: object.key.slice(PREVIEW_KEY_PREFIX.length),
          uploaded: object.uploaded,
        });
        continue;
      }
      const parsed = parseKey(object.key);
      if (!parsed) continue;
      if (now >= parsed.expiresAtEpochSeconds) {
        await env.BUCKET.delete([object.key, previewKey(parsed.token)]);
      } else {
        liveTokens.add(parsed.token);
      }
    }
    cursor = listed.truncated ? listed.cursor : undefined;
  } while (cursor);

  // second pass for previews whose media is gone for any reason
  for (const preview of previews) {
    const old = Date.now() - preview.uploaded.getTime() > ORPHAN_PREVIEW_GRACE_MS;
    if (old && !liveTokens.has(preview.token)) await env.BUCKET.delete(preview.key);
  }
}

async function findByToken(
  env: Env,
  token: string,
): Promise<{ key: string; expiresAtEpochSeconds: number } | null> {
  const listed = await env.BUCKET.list({ prefix: `${token}-`, limit: 1 });
  const object = listed.objects[0];
  if (!object) return null;
  const parsed = parseKey(object.key);
  return parsed ? { key: object.key, expiresAtEpochSeconds: parsed.expiresAtEpochSeconds } : null;
}

function previewKey(token: string): string {
  return `${PREVIEW_KEY_PREFIX}${token}`;
}

function objectKey(token: string, expiresAtEpochSeconds: number): string {
  return `${token}-${expiresAtEpochSeconds}`;
}

function parseKey(key: string): { token: string; expiresAtEpochSeconds: number } | null {
  const lastDash = key.lastIndexOf("-");
  if (lastDash === -1) return null;
  const expiresAtEpochSeconds = Number(key.slice(lastDash + 1));
  if (!Number.isFinite(expiresAtEpochSeconds)) return null;
  return { token: key.slice(0, lastDash), expiresAtEpochSeconds };
}

function randomToken(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(12));
  return [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function s3Endpoint(env: Env): string {
  return `https://${env.R2_ACCOUNT_ID}.r2.cloudflarestorage.com/${env.R2_BUCKET_NAME}`;
}

async function presign(
  env: Env,
  method: "PUT" | "GET",
  key: string,
  ttlSeconds: number,
  extraParams?: Record<string, string>,
): Promise<string> {
  const client = new AwsClient({
    accessKeyId: env.R2_ACCESS_KEY_ID,
    secretAccessKey: env.R2_SECRET_ACCESS_KEY,
    service: "s3",
    region: "auto",
  });
  const url = new URL(`${s3Endpoint(env)}/${key}`);
  url.searchParams.set("X-Amz-Expires", String(ttlSeconds));
  for (const [name, value] of Object.entries(extraParams ?? {})) {
    url.searchParams.set(name, value);
  }
  const signed = await client.sign(new Request(url.toString(), { method }), {
    aws: { signQuery: true },
  });
  return signed.url;
}
