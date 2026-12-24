const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "boss_dee_admin";
const ADMIN_EMAIL = "levaskamwajo@gmail.com";
const FAN_UID = "fan_user_001";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminDb() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
}

function spoofedEmailDb() {
  return testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
}

function fanDb() {
  return testEnv.authenticatedContext(FAN_UID, {
    email: "fan@example.com",
    email_verified: true,
  }).firestore();
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Public listeners can read published catalog and settings, but cannot read drafts, favourites, or write", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const created = new Date(Date.now() - 10000);
  await assertSucceeds(
    adminDb().collection("songs").doc("pub_song").set({
      title: "Public Track",
      artist: "DJ Boss Dee",
      albumName: "Single",
      releaseType: "SINGLE",
      releaseDate: "2026-12-21",
      audioUrl: "https://example.com/pub.mp3",
      durationMs: 120000,
      playCount: 0,
      published: true,
      featured: false,
      uploadedBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    adminDb().collection("songs").doc("draft_song").set({
      title: "Draft Track",
      artist: "DJ Boss Dee",
      albumName: "Single",
      releaseType: "SINGLE",
      releaseDate: "2026-12-21",
      audioUrl: "https://example.com/draft.mp3",
      durationMs: 120000,
      playCount: 0,
      published: false,
      featured: false,
      uploadedBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(unauth.collection("songs").where("published", "==", true).get());
  await assertSucceeds(unauth.collection("songs").doc("pub_song").get());
  await assertSucceeds(unauth.collection("albums").where("published", "==", true).get());
  await assertSucceeds(unauth.collection("settings").doc("booking").get());
  await assertSucceeds(unauth.collection("settings").doc("profile").get());

  // Drafts, unfiltered lists, private favourites, and writes remain strictly denied
  await assertFails(unauth.collection("songs").doc("draft_song").get());
  await assertFails(unauth.collection("songs").get());
  await assertFails(unauth.collection("users").doc(FAN_UID).collection("favourites").get());
  await assertFails(unauth.collection("songs").doc("pub_song").delete());
  await assertFails(
    unauth.collection("settings").doc("booking").set({
      whatsappNumber: "+260000000000",
      updatedAt: created,
    })
  );
});

test("Verified admin can CRUD songs & albums; fans & spoofed emails cannot write", async () => {
  const created = new Date(Date.now() - 10000);
  const songPayload = {
    title: "Test Track",
    artist: "DJ Boss Dee",
    albumName: "Test Mixtape",
    releaseType: "MIXTAPE",
    description: "Official drop",
    releaseDate: "2026-12-21",
    audioUrl: "https://firebasestorage.googleapis.com/v0/b/test/o/audio.mp3",
    durationMs: 180000,
    playCount: 0,
    published: true,
    featured: true,
    uploadedBy: ADMIN_UID,
    createdAt: created,
    updatedAt: created,
  };

  // Fan denied
  await assertFails(fanDb().collection("songs").doc("song_1").set(songPayload));
  // Unverified spoofed admin email denied
  await assertFails(spoofedEmailDb().collection("songs").doc("song_1").set(songPayload));
  // Verified admin allowed
  await assertSucceeds(adminDb().collection("songs").doc("song_1").set(songPayload));

  // Admin can update song details
  await assertSucceeds(
    adminDb().collection("songs").doc("song_1").update({
      title: "Updated Track",
      published: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Fan cannot read unpublished song
  await assertFails(fanDb().collection("songs").doc("song_1").get());
  // Fan unfiltered query denied
  await assertFails(fanDb().collection("songs").get());

  // Republish and check fan query + playCount +1
  await assertSucceeds(
    adminDb().collection("songs").doc("song_1").update({
      published: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(fanDb().collection("songs").where("published", "==", true).get());
  await assertSucceeds(
    fanDb().collection("songs").doc("song_1").update({
      playCount: 1,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  // Fan cannot jump playCount by +5 or edit title
  await assertFails(
    fanDb().collection("songs").doc("song_1").update({
      playCount: 6,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    fanDb().collection("songs").doc("song_1").update({
      title: "Hacked",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Albums CRUD
  await assertSucceeds(
    adminDb().collection("albums").doc("alb_1").set({
      title: "Test Album",
      releaseType: "ALBUM",
      releaseDate: "2026-12-21",
      description: "Album desc",
      trackIds: ["song_1"],
      published: true,
      featured: true,
      createdBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(fanDb().collection("albums").doc("alb_1").delete());
  await assertSucceeds(fanDb().collection("albums").where("published", "==", true).get());
  await assertSucceeds(adminDb().collection("albums").doc("alb_1").delete());
  await assertSucceeds(adminDb().collection("songs").doc("song_1").delete());
});

test("Admin updates profile & booking settings; fans can read only", async () => {
  const now = new Date(Date.now() - 2000);
  await assertFails(
    fanDb().collection("settings").doc("booking").set({
      whatsappNumber: "+260777789300",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb().collection("settings").doc("booking").set({
      whatsappNumber: "+260777789300",
      bookingHeading: "BOOK DJ BOSS DEE",
      bookingDescription: "Book for shows and events.",
      prefilledMessage: "Hello DJ Boss Dee!",
      updatedAt: now,
    })
  );
  await assertSucceeds(fanDb().collection("settings").doc("booking").get());

  await assertSucceeds(
    adminDb().collection("settings").doc("profile").set({
      artistName: "DJ Boss Dee",
      genre: "Hip-hop / Rap",
      biography: "Official bio",
      updatedAt: now,
    })
  );
  await assertSucceeds(fanDb().collection("settings").doc("profile").get());
  await assertFails(adminDb().collection("settings").doc("profile").delete());
});

test("Fans manage only their own favourites", async () => {
  const now = new Date(Date.now() - 1000);
  await assertSucceeds(
    fanDb().collection("users").doc(FAN_UID).collection("favourites").doc("song_1").set({
      userId: FAN_UID,
      songId: "song_1",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    adminDb().collection("users").doc(FAN_UID).collection("favourites").get()
  );
  await assertSucceeds(
    fanDb().collection("users").doc(FAN_UID).collection("favourites").doc("song_1").delete()
  );
});

test("Music videos & R2 storage settings enforce public read of published items and admin-only writes", async () => {
  const now = new Date(Date.now() - 2000);
  const unauth = testEnv.unauthenticatedContext().firestore();

  // Public video create denied for unauth and fan
  const videoPayload = {
    title: "Official Music Video",
    artist: "DJ Boss Dee",
    description: "Shot in Lusaka",
    videoKey: "videos/sample.mp4",
    videoUrl: "https://media.example.com/videos/sample.mp4",
    coverKey: "covers/sample.jpg",
    coverUrl: "https://media.example.com/covers/sample.jpg",
    releaseDate: "2026-12-21",
    durationMs: 210000,
    viewCount: 0,
    published: true,
    featured: true,
    uploadedBy: ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  };
  await assertFails(unauth.collection("videos").doc("vid_1").set(videoPayload));
  await assertFails(fanDb().collection("videos").doc("vid_1").set(videoPayload));
  await assertSucceeds(adminDb().collection("videos").doc("vid_1").set(videoPayload));

  // Public listener can read published video
  await assertSucceeds(unauth.collection("videos").where("published", "==", true).get());
  await assertSucceeds(unauth.collection("videos").doc("vid_1").get());

  // Draft video hidden from public
  await assertSucceeds(
    adminDb().collection("videos").doc("vid_draft").set({
      ...videoPayload,
      published: false,
    })
  );
  await assertFails(unauth.collection("videos").doc("vid_draft").get());

  // Non-secret R2 storage settings: admin write, public read
  await assertFails(
    fanDb().collection("settings").doc("storage").set({
      apiBaseUrl: "https://attacker.example",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb().collection("settings").doc("storage").set({
      apiBaseUrl: "https://r2-signer.example.com",
      publicBaseUrl: "https://media.example.com",
      bucketName: "bossdee-music",
      updatedAt: now,
    })
  );
  await assertSucceeds(unauth.collection("settings").doc("storage").get());
  await assertSucceeds(adminDb().collection("videos").doc("vid_1").delete());
});

