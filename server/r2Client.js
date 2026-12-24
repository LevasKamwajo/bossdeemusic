import crypto from "node:crypto";
import { S3Client, PutObjectCommand, DeleteObjectCommand, HeadBucketCommand } from "@aws-sdk/client-s3";
import { getSignedUrl } from "@aws-sdk/s3-request-presigner";

export const ALLOWED_FOLDERS = {
  songs: {
    contentTypes: new Set(["audio/mpeg", "audio/mp3"]),
    extensions: { "audio/mpeg": "mp3", "audio/mp3": "mp3" },
    maxBytes: 60 * 1024 * 1024, // 60 MB
  },
  videos: {
    contentTypes: new Set(["video/mp4"]),
    extensions: { "video/mp4": "mp4" },
    maxBytes: 250 * 1024 * 1024, // 250 MB
  },
  covers: {
    contentTypes: new Set(["image/jpeg", "image/jpg", "image/png"]),
    extensions: { "image/jpeg": "jpg", "image/jpg": "jpg", "image/png": "png" },
    maxBytes: 10 * 1024 * 1024, // 10 MB
  },
};

export function readR2Config(env = process.env) {
  const accountId = (env.R2_ACCOUNT_ID || "").trim();
  const accessKeyId = (env.R2_ACCESS_KEY_ID || "").trim();
  const secretAccessKey = (env.R2_SECRET_ACCESS_KEY || "").trim();
  const bucketName = (env.R2_BUCKET_NAME || "").trim();
  const publicBaseUrl = (env.R2_PUBLIC_BASE_URL || "").trim().replace(/\/+$/, "");
  const expiresIn = Math.min(
    Math.max(parseInt(env.PRESIGN_EXPIRES_SECONDS || "300", 10) || 300, 60),
    900
  );

  const missing = [];
  if (!accountId) missing.push("R2_ACCOUNT_ID");
  if (!accessKeyId) missing.push("R2_ACCESS_KEY_ID");
  if (!secretAccessKey) missing.push("R2_SECRET_ACCESS_KEY");
  if (!bucketName) missing.push("R2_BUCKET_NAME");

  return {
    accountId,
    accessKeyId,
    secretAccessKey,
    bucketName,
    publicBaseUrl,
    expiresIn,
    endpoint: accountId ? `https://${accountId}.r2.cloudflarestorage.com` : "",
    configured: missing.length === 0,
    missing,
  };
}

export function createR2Client(config) {
  if (!config.configured) {
    throw new Error(`Cloudflare R2 is not configured. Missing env vars: ${config.missing.join(", ")}`);
  }
  return new S3Client({
    region: "auto",
    endpoint: config.endpoint,
    credentials: {
      accessKeyId: config.accessKeyId,
      secretAccessKey: config.secretAccessKey,
    },
    forcePathStyle: true,
  });
}

export function validateUploadRequest({ folder, fileName, contentType, sizeBytes }) {
  const cleanFolder = String(folder || "").trim().toLowerCase();
  const rule = ALLOWED_FOLDERS[cleanFolder];
  if (!rule) {
    return { ok: false, status: 400, error: "Invalid folder. Use 'songs', 'videos', or 'covers'." };
  }

  const cleanMime = String(contentType || "").trim().toLowerCase().split(";")[0].trim();
  if (!rule.contentTypes.has(cleanMime)) {
    const allowedList = Array.from(rule.contentTypes).join(", ");
    return {
      ok: false,
      status: 400,
      error: `Unsupported content type '${cleanMime}' for ${cleanFolder}/. Allowed: ${allowedList}.`,
    };
  }

  const size = Number(sizeBytes);
  if (!Number.isFinite(size) || size <= 0) {
    return { ok: false, status: 400, error: "A valid positive file size (sizeBytes) is required." };
  }
  if (size > rule.maxBytes) {
    const mb = Math.round(rule.maxBytes / (1024 * 1024));
    return {
      ok: false,
      status: 413,
      error: `File exceeds the ${mb} MB limit for ${cleanFolder}/.`,
    };
  }

  const cleanBase = String(fileName || "upload")
    .replace(/[^a-zA-Z0-9._-]/g, "_")
    .replace(/\.{2,}/g, "_")
    .replace(/^_+/, "")
    .slice(0, 48)
    .replace(/\.[^.]+$/, "") || "asset";

  const ext = rule.extensions[cleanMime];
  const objectKey = `${cleanFolder}/${Date.now()}-${crypto.randomUUID()}-${cleanBase}.${ext}`;

  return {
    ok: true,
    folder: cleanFolder,
    contentType: cleanMime,
    sizeBytes: size,
    objectKey,
  };
}

export function validateObjectKey(key) {
  const cleanKey = String(key || "").trim();
  if (!cleanKey || cleanKey.includes("..") || cleanKey.startsWith("/") || cleanKey.includes("\\")) {
    return { ok: false, status: 400, error: "Invalid object key." };
  }
  const hasAllowedPrefix =
    cleanKey.startsWith("songs/") ||
    cleanKey.startsWith("videos/") ||
    cleanKey.startsWith("covers/");
  if (!hasAllowedPrefix) {
    return { ok: false, status: 400, error: "Object key must be inside songs/, videos/, or covers/." };
  }
  return { ok: true, objectKey: cleanKey };
}

export async function generatePresignedUpload(client, config, uploadMeta) {
  const command = new PutObjectCommand({
    Bucket: config.bucketName,
    Key: uploadMeta.objectKey,
    ContentType: uploadMeta.contentType,
    ContentLength: uploadMeta.sizeBytes,
  });

  const uploadUrl = await getSignedUrl(client, command, {
    expiresIn: config.expiresIn,
  });

  const publicUrl = config.publicBaseUrl
    ? `${config.publicBaseUrl}/${uploadMeta.objectKey}`
    : "";

  return {
    uploadUrl,
    objectKey: uploadMeta.objectKey,
    publicUrl,
    bucket: config.bucketName,
    expiresInSeconds: config.expiresIn,
    requiredHeaders: {
      "Content-Type": uploadMeta.contentType,
    },
  };
}

export async function deleteR2Object(client, config, objectKey) {
  await client.send(
    new DeleteObjectCommand({
      Bucket: config.bucketName,
      Key: objectKey,
    })
  );
  return { deleted: true, objectKey, bucket: config.bucketName };
}

export async function checkR2Health(client, config) {
  if (!config.configured) {
    return {
      ok: false,
      configured: false,
      bucket: config.bucketName || null,
      publicBaseUrl: config.publicBaseUrl || null,
      missing: config.missing,
      message: `R2 not configured on server. Missing: ${config.missing.join(", ")}`,
    };
  }
  await client.send(new HeadBucketCommand({ Bucket: config.bucketName }));
  return {
    ok: true,
    configured: true,
    bucket: config.bucketName,
    publicBaseUrl: config.publicBaseUrl || null,
    message: `Connected to Cloudflare R2 bucket "${config.bucketName}".`,
  };
}
