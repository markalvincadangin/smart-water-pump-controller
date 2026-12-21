/**
 * Smart Water Pump Controller — Cloud Functions
 * Sends FCM push notifications for high-risk events: dry-run, max-runtime, low tank, pump started.
 *
 * No email dependencies. Requires Firebase Cloud Messaging enabled on the project.
 * Users must store their FCM token at: /users/{uid}/notification_prefs/fcmTokens/{tokenId}
 */

import * as admin from "firebase-admin";
import { onValueCreated, onValueWritten } from "firebase-functions/v2/database";
import { logger } from "firebase-functions";
import {
  claimEventDelivery,
  claimThrottle,
  isDndActive,
  isNotificationPreferenceEnabled,
  parseTelemetryNumber,
  releaseEventDelivery,
  releaseThrottle,
  resolveDeviceOwnerUid,
} from "./notifications";
import { NOTIFICATION_POLICIES } from "./notificationPolicy";
import { resolveDeviceDisplayName } from "./notificationIdentity";

export {
  bootstrapDevice,
  setDeviceBootstrapState,
  requestWifiReprovision,
  claimDevice,
  startOwnershipTransfer,
  releaseDevice,
  cancelOwnershipPairing,
  checkAccountDeletionEligibility,
} from "./device_bootstrap";

admin.initializeApp();

// Firebase injects the RTDB URL only in the Functions runtime. Resolve the
// database lazily so local export discovery and deployment do not fail first.
const db = () => admin.database();

const MAX_DEVICE_EVENT_RECORDS = 50;

/**
 * Retains a bounded, server-authoritative diagnostic history for every device.
 *
 * Firmware can append WARN/ERROR records while disconnected/reconnecting, but
 * pruning belongs to a trusted backend principal: it cannot be bypassed by a
 * device request failure and it repairs histories created by older firmware.
 */
export const retainDeviceEvents = onValueCreated(
  {
    ref: "/devices/{deviceId}/events/{eventId}",
    region: "asia-southeast1",
  },
  async (event) => {
    const eventsRef = db().ref(`devices/${event.params.deviceId}/events`);

    await eventsRef.transaction((current: unknown) => {
      if (!current || typeof current !== "object" || Array.isArray(current)) {
        return current;
      }

      const entries = Object.entries(current as Record<string, unknown>);
      if (entries.length <= MAX_DEVICE_EVENT_RECORDS) {
        return current;
      }

      // RTDB push IDs sort chronologically, so keeping the greatest keys keeps
      // the newest records without trusting device-provided timestamps.
      const newestEntries = entries
        .sort(([left], [right]) => left.localeCompare(right))
        .slice(-MAX_DEVICE_EVENT_RECORDS);
      return Object.fromEntries(newestEntries);
    }, undefined, false);
  }
);

interface NotificationConfig {
  enabled?: boolean;
  fcmTokens?: Record<string, string>;  // tokenId -> FCM token
  dryRunAlert?: boolean;
  lowLevelAlert?: boolean;
  lowLevelThreshold?: number;
  pumpStartedAlert?: boolean;
  maxRuntimeAlert?: boolean; // canonical
  overflowAlert?: boolean; // legacy read-only fallback during migration
  dndEnabled?: boolean;
  dndStartHour?: number;
  dndEndHour?: number;
  timezone?: string;
}

async function sendPush(
  tokens: string[],
  title: string,
  body: string,
  tag: string,
  data: Record<string, string> = {}
): Promise<boolean> {
  if (tokens.length === 0) return false;
  const messaging = admin.messaging();
  const base = {
    notification: { title, body },
    data: { smartflow_notification: "true", tag, ...data },
    android: { priority: "high" as const, notification: { channelId: "pump_alerts" } },
    apns: { payload: { aps: { sound: "default", badge: 1 } } },
  };
  try {
    if (tokens.length === 1) {
      await messaging.send({ ...base, token: tokens[0] });
      return true;
    } else {
      const result = await messaging.sendEachForMulticast({ ...base, tokens });
      if (result.failureCount > 0) {
        result.responses.forEach((r: any, i: number) => {
          if (!r.success) logger.warn("FCM send failed for token", i, r.error?.message);
        });
      }
      return result.successCount > 0;
    }
  } catch (err) {
    logger.error("Push send failed:", err);
  }
  return false;
}

const getFcmTokens = (config: NotificationConfig): string[] =>
  config.fcmTokens ? Object.values(config.fcmTokens).filter(Boolean) : [];

async function getOwnerNotificationConfig(
  uid: string
): Promise<{ config: NotificationConfig; tokens: string[] } | null> {
  const snap = await db().ref(`users/${uid}/notification_prefs`).get();
  const config = (snap.val() as NotificationConfig | null) || {};
  if (!config.enabled) return null;
  const tokens = getFcmTokens(config);
  if (tokens.length === 0) return null;
  return { config, tokens };
}

export const onDeviceUpdated = onValueWritten(
  {
    ref: "/devices/{deviceId}",
    region: "asia-southeast1",
  },
  async (event: any) => {
    const after = event.data.after.val();
    const before = event.data.before?.val();

    if (!after) return;

    const ownerUid = resolveDeviceOwnerUid(after);
    if (!ownerUid) return;

    // Extract data from V2 schema
    const deviceId = event.params.deviceId;
    const waterLevel = parseTelemetryNumber(after.telemetry?.water_level_percent);
    const flowRate = parseTelemetryNumber(after.telemetry?.flow_rate_lpm);
    const isRunning = after.shadow?.reported?.is_running === true;
    const wasRunning = before?.shadow?.reported?.is_running === true;
    const pumpJustStarted = isRunning && !wasRunning;

    // Avoid unnecessary RTDB reads if neither alert condition can trigger.
    if (waterLevel === null && !pumpJustStarted) return;

    const ownerPrefs = await getOwnerNotificationConfig(ownerUid);
    if (!ownerPrefs) return;

    const { config, tokens } = ownerPrefs;
    const deviceDisplayName = resolveDeviceDisplayName(after.metadata, deviceId);
    const threshold = config.lowLevelThreshold ?? 20;

    // 1. Low tank level (only when valid water_level_percent telemetry is present)
    if (
      waterLevel !== null &&
      waterLevel <= threshold &&
      isNotificationPreferenceEnabled(config, "lowLevelAlert") &&
      !isDndActive(config)
    ) {
      if (await claimThrottle(db(), ownerUid, "lowLevel")) {
        const sent = await sendPush(
          tokens,
          `⚠ Low Tank — ${deviceDisplayName}`,
          `Water at ${waterLevel}% (threshold: ${threshold}%). Pump: ${isRunning ? "Running" : "Stopped"}.`,
          "lowLevel",
          { deviceId }
        );
        if (!sent) await releaseThrottle(db(), ownerUid, "lowLevel");
      }
    }

    // 2. Pump just started
    if (
      pumpJustStarted &&
      isNotificationPreferenceEnabled(config, "pumpStartedAlert") &&
      !isDndActive(config)
    ) {
      if (await claimThrottle(db(), ownerUid, "pumpStarted")) {
        const tankText = waterLevel !== null ? `${waterLevel}%` : "N/A";
        const flowText = flowRate !== null ? `${flowRate.toFixed(1)} LPM` : "N/A";
        const sent = await sendPush(
          tokens,
          `▶ Pump Started — ${deviceDisplayName}`,
          `Tank: ${tankText}, Flow: ${flowText}`,
          "pumpStarted",
          { deviceId }
        );
        if (!sent) await releaseThrottle(db(), ownerUid, "pumpStarted");
      }
    }
  }
);

export const onDeviceEventCreated = onValueCreated(
  {
    ref: "/devices/{deviceId}/events/{eventId}",
    region: "asia-southeast1",
  },
  async (event) => {
    const eventData = event.data.val();
    if (!eventData) return;

    const code = eventData.code;
    const policy = NOTIFICATION_POLICIES[code];
    if (!policy) return;

    const deviceId = event.params.deviceId;
    const [ownershipSnap, metadataSnap] = await Promise.all([
      db().ref(`devices/${deviceId}/ownership`).get(),
      db().ref(`devices/${deviceId}/metadata`).get(),
    ]);
    const metadata = metadataSnap.val();
    const ownerUid = resolveDeviceOwnerUid({
      ownership: ownershipSnap.val(),
      metadata,
    });
    if (!ownerUid) return;

    const ownerPrefs = await getOwnerNotificationConfig(ownerUid);
    if (!ownerPrefs) return;

    const { config, tokens } = ownerPrefs;
    if (!isNotificationPreferenceEnabled(config, policy.preferenceKey)) return;
    if (!policy.dndCritical && isDndActive(config)) return;
    if (!(await claimEventDelivery(db(), ownerUid, deviceId, event.params.eventId))) return;
    if (!(await claimThrottle(db(), ownerUid, policy.throttleKey))) {
      await releaseEventDelivery(db(), ownerUid, deviceId, event.params.eventId);
      return;
    }

    const deviceDisplayName = resolveDeviceDisplayName(metadata, deviceId);

    let sent = false;
    if (code === "EVT_DRY_RUN_LOCKOUT") {
      sent = await sendPush(
        tokens,
        `⚠ Dry-Run Lockout — ${deviceDisplayName}`,
        "No flow detected. Check pump and water source.",
        policy.throttleKey,
        {
          eventCode: code,
          eventId: event.params.eventId,
          deviceId,
        }
      );
    } else if (code === "EVT_MAX_RUNTIME_EXCEEDED") {
      sent = await sendPush(
        tokens,
        `⚠ Maximum Runtime Protection — ${deviceDisplayName}`,
        "Maximum pump runtime was exceeded. Check the tank, pump, and sensors.",
        policy.throttleKey,
        {
          eventCode: code,
          eventId: event.params.eventId,
          deviceId,
        }
      );
    }
    if (!sent) {
      await releaseThrottle(db(), ownerUid, policy.throttleKey);
      await releaseEventDelivery(db(), ownerUid, deviceId, event.params.eventId);
    }
  }
);
