import http from "node:http";
import {
  readR2Config,
  createR2Client,
  validateUploadRequest,
  validateObjectKey,
  generatePresignedUpload,
  deleteR2Object,
  checkR2Health,
} from "./r2Client.js";
import { verifyAdminBearerToken } from "./authVerify.js";

function sendJson(res, status, data, corsOrigin = "*") {
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": corsOrigin,
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
    "Cache-Control": "no-store",
  });
  res.end(JSON.stringify(data));
}

async function readJsonBody(req, maxBytes = 64 * 1024) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > maxBytes) {
        reject(new Error("Request body too large."));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      try {
        const raw = Buffer.concat(chunks).toString("utf8");
        resolve(raw ? JSON.parse(raw) : {});
      } catch {
        reject(new Error("Invalid JSON body."));
      }
    });
    req.on("error", reject);
  });
}

export function createAppServer(options = {}) {
  const env = options.env || process.env;
  const corsOrigin = env.CORS_ORIGIN || "*";
  const verifyAdmin = options.verifyAdmin || ((authHeader) => verifyAdminBearerToken(authHeader, env));
  const r2Config = readR2Config(env);
  const r2Client = options.s3Client || (r2Config.configured ? createR2Client(r2Config) : null);

  return http.createServer(async (req, res) => {
    const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);

    if (req.method === "OPTIONS") {
      sendJson(res, 204, {}, corsOrigin);
      return;
    }

    try {
      // Health check — tests real R2 HeadBucket connectivity when credentials are configured
      if (req.method === "GET" && (url.pathname === "/health" || url.pathname === "/api/r2/health")) {
        if (!r2Client || !r2Config.configured) {
          sendJson(
            res,
            503,
            {
              ok: false,
              configured: false,
              bucket: r2Config.bucketName || null,
              missing: r2Config.missing,
              message: `Cloudflare R2 not configured. Missing env vars: ${r2Config.missing.join(", ")}`,
            },
            corsOrigin
          );
          return;
        }
        const health = await checkR2Health(r2Client, r2Config);
        sendJson(res, health.ok ? 200 : 503, health, corsOrigin);
        return;
      }

      // Generate short-lived presigned PUT upload URL (Admin only)
      if (req.method === "POST" && url.pathname === "/api/r2/presign-upload") {
        const auth = await verifyAdmin(req.headers.authorization || "");
        if (!auth.ok) {
          sendJson(res, auth.status, { ok: false, error: auth.error }, corsOrigin);
          return;
        }
        if (!r2Client || !r2Config.configured) {
          sendJson(
            res,
            503,
            {
              ok: false,
              error: `Cloudflare R2 is not configured on the server. Missing: ${r2Config.missing.join(", ")}`,
            },
            corsOrigin
          );
          return;
        }

        const body = await readJsonBody(req);
        const validation = validateUploadRequest({
          folder: body.folder,
          fileName: body.fileName,
          contentType: body.contentType,
          sizeBytes: body.sizeBytes,
        });
        if (!validation.ok) {
          sendJson(res, validation.status, { ok: false, error: validation.error }, corsOrigin);
          return;
        }

        const signed = await generatePresignedUpload(r2Client, r2Config, validation);
        sendJson(res, 200, { ok: true, ...signed }, corsOrigin);
        return;
      }

      // Delete an object inside songs/, videos/, or covers/ (Admin only)
      if (req.method === "POST" && url.pathname === "/api/r2/delete-object") {
        const auth = await verifyAdmin(req.headers.authorization || "");
        if (!auth.ok) {
          sendJson(res, auth.status, { ok: false, error: auth.error }, corsOrigin);
          return;
        }
        if (!r2Client || !r2Config.configured) {
          sendJson(res, 503, { ok: false, error: "Cloudflare R2 is not configured." }, corsOrigin);
          return;
        }

        const body = await readJsonBody(req);
        const keyCheck = validateObjectKey(body.objectKey);
        if (!keyCheck.ok) {
          sendJson(res, keyCheck.status, { ok: false, error: keyCheck.error }, corsOrigin);
          return;
        }

        const result = await deleteR2Object(r2Client, r2Config, keyCheck.objectKey);
        sendJson(res, 200, { ok: true, ...result }, corsOrigin);
        return;
      }

      sendJson(res, 404, { ok: false, error: "Endpoint not found." }, corsOrigin);
    } catch (err) {
      console.error("[BossDee R2 Server Error]", err);
      sendJson(
        res,
        500,
        { ok: false, error: err?.message || "Internal server error." },
        corsOrigin
      );
    }
  });
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const port = parseInt(process.env.PORT || "8787", 10);
  const server = createAppServer();
  server.listen(port, () => {
    console.log(`BossDee Music R2 server listening on http://localhost:${port}`);
  });
}
