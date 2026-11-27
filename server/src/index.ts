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

const LINK_PATTERN = /^\/l\/(\d+-[0-9a-f]+)$/;

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "POST" && url.pathname === "/uploads") {
      return handleCreateUpload(request, env);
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

async function handleCreateUpload(request: Request, env: Env): Promise<Response> {
  if (request.headers.get("Authorization") !== `Bearer ${env.UPLOAD_SECRET}`) {
    return new Response("unauthorized", { status: 401 });
  }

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
  // the expiry lives in the key itself, so checking or sweeping a link never
  // needs a side database - just the key it's already holding.
  const key = `${expiresAtEpochSeconds}-${randomToken()}`;

  const uploadUrl = await presign(env, "PUT", key, UPLOAD_URL_TTL_SECONDS);
  const shareUrl = `${env.PUBLIC_BASE_URL}/l/${key}`;

  return Response.json({ uploadUrl, shareUrl, expiresAtEpochSeconds });
}

async function handleLink(key: string, env: Env): Promise<Response> {
  const expiresAtEpochSeconds = Number(key.split("-")[0]);
  const now = Math.floor(Date.now() / 1000);
  if (!Number.isFinite(expiresAtEpochSeconds) || now >= expiresAtEpochSeconds) {
    await env.BUCKET.delete(key).catch(() => {});
    return new Response("this link has expired", { status: 410 });
  }

  const downloadUrl = await presign(env, "GET", key, DOWNLOAD_URL_TTL_SECONDS);
  return Response.redirect(downloadUrl, 302);
}

async function sweepExpired(env: Env): Promise<void> {
  const now = Math.floor(Date.now() / 1000);
  let cursor: string | undefined;
  do {
    const listed = await env.BUCKET.list({ cursor, limit: 1000 });
    for (const object of listed.objects) {
      const expiresAtEpochSeconds = Number(object.key.split("-")[0]);
      if (Number.isFinite(expiresAtEpochSeconds) && now >= expiresAtEpochSeconds) {
        await env.BUCKET.delete(object.key);
      }
    }
    cursor = listed.truncated ? listed.cursor : undefined;
  } while (cursor);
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
