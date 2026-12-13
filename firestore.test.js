const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_123";
const BOB_UID = "bob_user_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Alice Sharma",
    city: "Bengaluru",
    area: "Indiranagar",
    pincode: "560038",
    latitude: 12.9784,
    longitude: 77.6408,
    refreshIntervalMinutes: 3,
    notificationsEnabled: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validAlertPayload(uid, ts) {
  return {
    userId: uid,
    productName: "Amul Taaza Toned Milk",
    category: "Dairy & Fresh",
    unitLabel: "1 L",
    targetPrice: 54.0,
    currentBestPrice: 56.0,
    currentBestPlatform: "Zepto",
    currentBestStore: "Zepto Dark Store Indiranagar (0.8 km)",
    locationLabel: "Indiranagar, Bengaluru 560038",
    active: true,
    triggered: false,
    lastCheckedAt: ts,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validComparisonPayload(uid, ts) {
  return {
    userId: uid,
    query: "Aashirvaad Shudh Chakki Atta 5 kg",
    category: "Staples",
    unitLabel: "5 kg",
    locationLabel: "Indiranagar, Bengaluru",
    pincode: "560038",
    bestPlatform: "Blinkit",
    bestPrice: 229.0,
    highestPrice: 265.0,
    savingsAmount: 36.0,
    savingsPercent: 13.6,
    nearestStoreSummary: "Blinkit Hub 100ft Rd (0.6 km, 9 mins)",
    analysisSummary: "Blinkit beats market average by 11% with free delivery over Rs 199.",
    platformCount: 8,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validNotificationPayload(uid, alertId, ts) {
  return {
    userId: uid,
    alertId: alertId,
    productName: "Amul Taaza Toned Milk",
    platform: "Zepto",
    nearestStore: "Zepto Dark Store Indiranagar (0.8 km)",
    droppedPrice: 52.0,
    targetPrice: 54.0,
    locationLabel: "Indiranagar, Bengaluru 560038",
    read: false,
    createdAt: ts,
    updatedAt: ts,
  };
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 5000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, ts))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("priceAlerts").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("comparisons").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("notifications").get()
  );
});

test("UserProfile: owner create, location & refresh updates succeed; >5 min interval & shadow fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Location update action
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      city: "Mumbai",
      area: "Bandra West",
      pincode: "400050",
      latitude: 19.0596,
      longitude: 72.8295,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Refresh interval update within 1..5 min succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      refreshIntervalMinutes: 5,
      notificationsEnabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Refresh interval > 5 min fails (enforces max 5 min delay)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      refreshIntervalMinutes: 10,
      notificationsEnabled: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Immutable createdAt tamper fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost / shadow field injection fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      city: "Hijacked",
      area: "Nowhere",
      pincode: "000000",
      latitude: 0,
      longitude: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("PriceAlerts: owner CRUD, live price refresh, threshold edits succeed; cross-user & invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Empty subcollection list query succeeds for owner (verifies allow list doesn't reference existing())
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("priceAlerts").get()
  );

  // Valid create
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_1")
      .set(validAlertPayload(ALICE_UID, created))
  );

  // Action: live price refresh update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_1")
      .update({
        currentBestPrice: 51.0,
        currentBestPlatform: "Blinkit",
        currentBestStore: "Blinkit Indiranagar (0.5 km)",
        locationLabel: "Indiranagar, Bengaluru 560038",
        triggered: true,
        lastCheckedAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Action: edit target threshold
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_1")
      .update({
        targetPrice: 49.0,
        active: true,
        triggered: false,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Reject extra @DocumentId 'id' field on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_2")
      .set({
        id: "alert_2",
        ...validAlertPayload(ALICE_UID, created),
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_future")
      .set(validAlertPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Reject invalid category
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_badcat")
      .set({
        ...validAlertPayload(ALICE_UID, created),
        category: "InvalidCategory",
      })
  );

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("priceAlerts").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("priceAlerts").doc("alert_1").delete()
  );

  // Owner delete
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("priceAlerts").doc("alert_1").delete()
  );
});

test("SavedComparisons: owner create, list, refresh update & delete succeed; cross-user fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("comparisons")
      .doc("comp_1")
      .set(validComparisonPayload(ALICE_UID, created))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("comparisons").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("comparisons")
      .doc("comp_1")
      .update({
        locationLabel: "Indiranagar, Bengaluru",
        pincode: "560038",
        bestPlatform: "Zepto",
        bestPrice: 224.0,
        highestPrice: 265.0,
        savingsAmount: 41.0,
        savingsPercent: 15.5,
        nearestStoreSummary: "Zepto Hub 12th Main (0.7 km, 8 mins)",
        analysisSummary: "New drop on Zepto! Best time to buy.",
        platformCount: 8,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("comparisons").doc("comp_1").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("comparisons").doc("comp_1").delete()
  );
});

test("PriceDropNotifications: requires existing alertId, allows mark read, blocks orphaned or cross-user writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Orphaned notification without existing alertId fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notifications")
      .doc("notif_orphan")
      .set(validNotificationPayload(ALICE_UID, "missing_alert", created))
  );

  // Create parent alert first
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("priceAlerts")
      .doc("alert_parent")
      .set(validAlertPayload(ALICE_UID, created))
  );

  // Valid notification referencing existing alert succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notifications")
      .doc("notif_1")
      .set(validNotificationPayload(ALICE_UID, "alert_parent", created))
  );

  // Mark read succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notifications")
      .doc("notif_1")
      .update({
        read: true,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Tampering droppedPrice on update fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notifications")
      .doc("notif_1")
      .update({
        droppedPrice: 1.0,
        read: true,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Cross-user read fails
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notifications").get()
  );
});
