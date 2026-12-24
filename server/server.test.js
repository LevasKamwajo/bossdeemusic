import test from "node:test";
import assert from "node:assert/strict";
import { S3Client } from "@aws-sdk/client-s3";
import {
  readR2Config,
  validateUploadRequest,
  validateObjectKey,
  generatePresignedUpload,
} from "./r2Client.js";
import { createAppServer } from "./index.js";

const MOCK_ENV = {
  R2_ACCOUNT_ID: "testaccount123456",
  R2_ACCESS_KEY_ID: "test_access_key",
  R2_SECRET_ACCESS_KEY: "test_secret_key_never_exposed",
  R2_BUCKET_NAME: "bossdee-music",
  R2_PUBLIC_BASE_URL: "https://media.bossdeemusic.example",
  FIREBASE_PROJECT_ID: "gen-lang-client-0678261178",
  ADMIN_EMAILS: "levaskamwajo@gmail.com",
  PRESIGN_EXPIRES_SECONDS: "300",
};

test("validateUploadRequest enforces folder, MIME type, and file size caps", () => {
  const mp3 = validateUploadRequest({
    folder: "songs",
    fileName: "my track.mp3",
    contentType: "audio/mpeg",
    sizeBytes: 5 * 1024 * 1024,
  });
  assert.equal(mp3.ok, true);
  assert.match(mp3.objectKey, /^songs\/.*\.mp3$/);

  const mp4 = validateUploadRequest({
    folder: "videos",
    fileName: "official video.mp4",
    contentType: "video/mp4",
    sizeBytes: 50 * 1024 * 1024,
  });
  assert.equal(mp4.ok, true);
  assert.match(mp4.objectKey, /^videos\/.*\.mp4$/);

  const cover = validateUploadRequest({
    folder: "covers",
    fileName: "artwork.png",
    contentType: "image/png",
    sizeBytes: 2 * 1024 * 1024,
  });
  assert.equal(cover.ok, true);
  assert.match(cover.objectKey, /^covers\/.*\.png$/);

  // Reject bad folder
  assert.equal(
    validateUploadRequest({ folder: "private", fileName: "a.mp3", contentType: "audio/mpeg", sizeBytes: 100 }).ok,
    false
  );
  // Reject wrong MIME in songs/
  assert.equal(
    validateUploadRequest({ folder: "songs", fileName: "a.exe", contentType: "application/octet-stream", sizeBytes: 100 }).ok,
    false
  );
  // Reject oversized cover (>10MB)
  assert.equal(
    validateUploadRequest({ folder: "covers", fileName: "huge.jpg", contentType: "image/jpeg", sizeBytes: 12 * 1024 * 1024 }).ok,
    false
  );
  // Reject path traversal keys
  assert.equal(validateObjectKey("songs/../../secret").ok, false);
  assert.equal(validateObjectKey("other/file.mp3").ok, false);
  assert.equal(validateObjectKey("videos/123-abc.mp4").ok, true);
});

test("generatePresignedUpload produces valid AWS SigV4 R2 PUT URLs scoped to bossdee-music bucket", async () => {
  const cfg = readR2Config(MOCK_ENV);
  const client = new S3Client({
    region: "auto",
    endpoint: cfg.endpoint,
    credentials: { accessKeyId: cfg.accessKeyId, secretAccessKey: cfg.secretAccessKey },
    forcePathStyle: true,
  });
  const meta = validateUploadRequest({
    folder: "songs",
    fileName: "boss_dee.mp3",
    contentType: "audio/mpeg",
    sizeBytes: 1024 * 1024,
  });
  const signed = await generatePresignedUpload(client, cfg, meta);
  assert.equal(signed.bucket, "bossdee-music");
  assert.equal(signed.expiresInSeconds, 300);
  assert.ok(signed.uploadUrl.startsWith("https://testaccount123456.r2.cloudflarestorage.com/bossdee-music/songs/"));
  assert.ok(signed.uploadUrl.includes("X-Amz-Signature="));
  assert.ok(signed.publicUrl.startsWith("https://media.bossdeemusic.example/songs/"));
  assert.equal(signed.uploadUrl.includes(MOCK_ENV.R2_SECRET_ACCESS_KEY), false);
});

test("HTTP server blocks unauthenticated/non-admin presign requests and serves signed URLs to verified admins", async () => {
  const cfg = readR2Config(MOCK_ENV);
  const mockS3 = new S3Client({
    region: "auto",
    endpoint: cfg.endpoint,
    credentials: { accessKeyId: cfg.accessKeyId, secretAccessKey: cfg.secretAccessKey },
    forcePathStyle: true,
  });

  const server = createAppServer({
    env: MOCK_ENV,
    s3Client: mockS3,
    verifyAdmin: async (authHeader) => {
      if (authHeader === "Bearer valid_admin_token") {
        return { ok: true, uid: "admin_uid", email: "levaskamwajo@gmail.com" };
      }
      if (authHeader === "Bearer fan_token") {
        return { ok: false, status: 403, error: "Administrator access required." };
      }
      return { ok: false, status: 401, error: "Missing Authorization Bearer token." };
    },
  });

  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;

  try {
    // 1. Unauthenticated denied (401)
    const unauth = await fetch(`${base}/api/r2/presign-upload`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ folder: "songs", fileName: "a.mp3", contentType: "audio/mpeg", sizeBytes: 1024 }),
    });
    assert.equal(unauth.status, 401);

    // 2. Non-admin denied (403)
    const fan = await fetch(`${base}/api/r2/presign-upload`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer fan_token" },
      body: JSON.stringify({ folder: "songs", fileName: "a.mp3", contentType: "audio/mpeg", sizeBytes: 1024 }),
    });
    assert.equal(fan.status, 403);

    // 3. Verified admin gets presigned URL for MP3, MP4, Cover
    for (const sample of [
      { folder: "songs", fileName: "track.mp3", contentType: "audio/mpeg", sizeBytes: 2048 },
      { folder: "videos", fileName: "clip.mp4", contentType: "video/mp4", sizeBytes: 8192 },
      { folder: "covers", fileName: "cover.jpg", contentType: "image/jpeg", sizeBytes: 1024 },
    ]) {
      const okRes = await fetch(`${base}/api/r2/presign-upload`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: "Bearer valid_admin_token" },
        body: JSON.stringify(sample),
      });
      assert.equal(okRes.status, 200);
      const data = await okRes.json();
      assert.equal(data.ok, true);
      assert.ok(data.objectKey.startsWith(`${sample.folder}/`));
      assert.ok(data.uploadUrl.includes("X-Amz-Signature="));
    }

    // 4. Reject invalid MIME even for admin
    const badMime = await fetch(`${base}/api/r2/presign-upload`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer valid_admin_token" },
      body: JSON.stringify({ folder: "videos", fileName: "bad.avi", contentType: "video/x-msvideo", sizeBytes: 1024 }),
    });
    assert.equal(badMime.status, 400);
  } finally {
    server.close();
  }
});
