import crypto from "node:crypto";

const GOOGLE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

let cachedKeys = null;
let cacheExpiryMs = 0;

function base64UrlToBuffer(str) {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
  return Buffer.from(padded, "base64");
}

async function fetchGooglePublicKeys() {
  const now = Date.now();
  if (cachedKeys && now < cacheExpiryMs) return cachedKeys;

  const res = await fetch(GOOGLE_JWKS_URL);
  if (!res.ok) {
    throw new Error(`Failed to fetch Firebase public keys (HTTP ${res.status}).`);
  }
  const body = await res.json();
  const map = new Map();
  for (const jwk of body.keys || []) {
    if (jwk.kid) {
      map.set(jwk.kid, crypto.createPublicKey({ key: jwk, format: "jwk" }));
    }
  }
  const cc = res.headers.get("cache-control") || "";
  const maxAgeMatch = cc.match(/max-age=(\d+)/);
  const ttlSec = maxAgeMatch ? parseInt(maxAgeMatch[1], 10) : 3600;
  cachedKeys = map;
  cacheExpiryMs = now + Math.max(ttlSec, 60) * 1000;
  return map;
}

export function getAllowedAdminEmails(env = process.env) {
  return new Set(
    String(env.ADMIN_EMAILS || "levaskamwajo@gmail.com")
      .split(",")
      .map((s) => s.trim().toLowerCase())
      .filter(Boolean)
  );
}

/**
 * Verifies a Firebase Auth ID token using Google's official JWKS keys (RS256)
 * and confirms the caller is a verified DJ Boss Dee administrator.
 */
export async function verifyAdminBearerToken(authHeader, env = process.env) {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    return { ok: false, status: 401, error: "Missing Authorization Bearer token." };
  }
  const token = authHeader.slice("Bearer ".length).trim();
  const parts = token.split(".");
  if (parts.length !== 3) {
    return { ok: false, status: 401, error: "Malformed ID token." };
  }

  const projectId = (env.FIREBASE_PROJECT_ID || "").trim();
  if (!projectId) {
    return { ok: false, status: 500, error: "FIREBASE_PROJECT_ID is not configured on the server." };
  }

  let header;
  let payload;
  try {
    header = JSON.parse(base64UrlToBuffer(parts[0]).toString("utf8"));
    payload = JSON.parse(base64UrlToBuffer(parts[1]).toString("utf8"));
  } catch {
    return { ok: false, status: 401, error: "Could not decode ID token." };
  }

  if (header.alg !== "RS256" || !header.kid) {
    return { ok: false, status: 401, error: "Unsupported token algorithm." };
  }

  let keyMap;
  try {
    keyMap = await fetchGooglePublicKeys();
  } catch (e) {
    return { ok: false, status: 503, error: e.message };
  }

  const publicKey = keyMap.get(header.kid);
  if (!publicKey) {
    return { ok: false, status: 401, error: "Unknown signing key." };
  }

  const verifier = crypto.createVerify("RSA-SHA256");
  verifier.update(`${parts[0]}.${parts[1]}`);
  verifier.end();
  const validSig = verifier.verify(publicKey, base64UrlToBuffer(parts[2]));
  if (!validSig) {
    return { ok: false, status: 401, error: "Invalid token signature." };
  }

  const nowSec = Math.floor(Date.now() / 1000);
  if (payload.aud !== projectId) {
    return { ok: false, status: 401, error: "Token audience mismatch." };
  }
  if (payload.iss !== `https://securetoken.google.com/${projectId}`) {
    return { ok: false, status: 401, error: "Token issuer mismatch." };
  }
  if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
    return { ok: false, status: 401, error: "Token has expired." };
  }
  if (!payload.sub) {
    return { ok: false, status: 401, error: "Token missing subject UID." };
  }

  const allowedAdmins = getAllowedAdminEmails(env);
  const email = String(payload.email || "").toLowerCase();
  const isVerifiedAdmin = payload.email_verified === true && allowedAdmins.has(email);

  if (!isVerifiedAdmin) {
    return { ok: false, status: 403, error: "Administrator access required." };
  }

  return { ok: true, uid: payload.sub, email };
}
