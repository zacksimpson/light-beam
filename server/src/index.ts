import { AwsClient } from "aws4fetch";

export interface Env {
  BUCKET: R2Bucket;
  UPLOAD_SECRET: string;
  R2_ACCOUNT_ID: string;
  R2_ACCESS_KEY_ID: string;
  R2_SECRET_ACCESS_KEY: string;
  R2_BUCKET_NAME: string;
  PUBLIC_BASE_URL: string;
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
const UPLOAD_ITEM_PATTERN = new RegExp(`^/uploads/([0-9a-f]{${TOKEN_HEX_CHARS}})$`);

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === "/uploads") {
      if (request.method === "POST") return handleCreateUpload(request, env);
      if (request.method === "GET") return handleListUploads(request, env);
    }

    const itemMatch = url.pathname.match(UPLOAD_ITEM_PATTERN);
    if (itemMatch) {
      if (request.method === "DELETE") return handleDeleteUpload(itemMatch[1], request, env);
      if (request.method === "PATCH") return handleAdjustExpiry(itemMatch[1], request, env);
    }

    const linkMatch = url.pathname.match(LINK_PATTERN);
    if (request.method === "GET" && linkMatch) {
      return handleLink(linkMatch[1], env);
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
  const shareUrl = `${env.PUBLIC_BASE_URL}/l/${token}`;

  return Response.json({ uploadUrl, shareUrl, expiresAtEpochSeconds, token });
}

async function handleLink(token: string, env: Env): Promise<Response> {
  const found = await findByToken(env, token);
  const now = Math.floor(Date.now() / 1000);
  if (!found || now >= found.expiresAtEpochSeconds) {
    if (found) await env.BUCKET.delete(found.key).catch(() => {});
    return new Response("this link has expired", { status: 410 });
  }

  const downloadUrl = await presign(env, "GET", found.key, DOWNLOAD_URL_TTL_SECONDS);
  return Response.redirect(downloadUrl, 302);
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
        shareUrl: `${env.PUBLIC_BASE_URL}/l/${parsed.token}`,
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
  let cursor: string | undefined;
  do {
    const listed = await env.BUCKET.list({ cursor, limit: 1000 });
    for (const object of listed.objects) {
      const parsed = parseKey(object.key);
      if (parsed && now >= parsed.expiresAtEpochSeconds) {
        await env.BUCKET.delete(object.key);
      }
    }
    cursor = listed.truncated ? listed.cursor : undefined;
  } while (cursor);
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
): Promise<string> {
  const client = new AwsClient({
    accessKeyId: env.R2_ACCESS_KEY_ID,
    secretAccessKey: env.R2_SECRET_ACCESS_KEY,
    service: "s3",
    region: "auto",
  });
  const url = new URL(`${s3Endpoint(env)}/${key}`);
  url.searchParams.set("X-Amz-Expires", String(ttlSeconds));
  const signed = await client.sign(new Request(url.toString(), { method }), {
    aws: { signQuery: true },
  });
  return signed.url;
}
