import { describe, it, before, after, beforeEach } from 'node:test';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from '@firebase/rules-unit-testing';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const rulesPath = path.resolve(__dirname, '..', 'database.rules.json');

const PROJECT_ID = 'demo-smarthomeai';
const DB_HOST = '127.0.0.1';
const DB_PORT = 9000;
const SERVER_TS = { '.sv': 'timestamp' };
const PAST_TS = Date.now() - 86_400_000;

let testEnv;

function dbFor(uid) {
  if (!uid) {
    return testEnv.unauthenticatedContext().database();
  }
  return testEnv.authenticatedContext(uid).database();
}

function buildBaseSeed() {
  return {
    users: {
      uA: { displayName: 'Owner A', createdAt: PAST_TS, updatedAt: PAST_TS },
      uB: { displayName: 'Member B', createdAt: PAST_TS, updatedAt: PAST_TS },
      uC: { displayName: 'Stranger C', createdAt: PAST_TS, updatedAt: PAST_TS }
    },
    userHomes: {
      uA: { home_A001: 'owner' },
      uB: { home_A001: 'member' }
    },
    homes: {
      home_A001: {
        meta: {
          name: 'Nha Chinh A',
          ownerUid: 'uA',
          createdAt: PAST_TS,
          schemaVersion: 1
        },
        members: {
          uA: { role: 'owner', addedAt: PAST_TS, addedBy: 'uA' },
          uB: { role: 'member', addedAt: PAST_TS, addedBy: 'uA' }
        },
        devices: {
          dev_D1001: {
            name: 'Living Room ESP32',
            model: 'esp32-smarthome',
            status: 'active',
            deviceAuthUid: 'dev1',
            createdAt: PAST_TS,
            createdBy: 'uA'
          },
          dev_D3001: {
            name: 'Revoked ESP32',
            model: 'esp32-smarthome',
            status: 'revoked',
            deviceAuthUid: 'dev_revoked',
            createdAt: PAST_TS,
            createdBy: 'uA'
          }
        },
        deviceData: {
          dev_D1001: {
            config: {
              rev: 1,
              updatedBy: 'uA',
              updatedAt: PAST_TS,
              tempLimit: 35,
              humLimit: 80,
              coldLimit: 18,
              autoAlarm: true
            }
          }
        }
      }
    }
  };
}

const OTHER_PROBE_PATH = '__smoke_mq2_sync_probe__';
const OWN_PROBE_PATH = '__device_direct_state_sync_probe__';
const SLEEP = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function waitForExclusiveEmulatorAccess() {
  const probeId = `${process.pid}_${Date.now()}`;
  const requiredQuietMs = 2500;
  const pollMs = 100;
  const maxWaitMs = 30_000;
  const startMs = Date.now();
  let stableSinceMs = null;

  while (Date.now() - startMs < maxWaitMs) {
    let otherPresent = false;
    let matches = false;

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.database();
      const otherSnap = await db.ref(OTHER_PROBE_PATH).once('value');
      if (otherSnap.exists()) {
        otherPresent = true;
        return;
      }
      const ownRef = db.ref(OWN_PROBE_PATH);
      const ownSnap = await ownRef.once('value');
      if (ownSnap.val() === probeId) {
        matches = true;
      } else {
        await ownRef.set(probeId);
      }
    });

    if (otherPresent) {
      stableSinceMs = null;
      await SLEEP(pollMs);
      continue;
    }

    if (matches) {
      if (stableSinceMs === null) {
        stableSinceMs = Date.now();
      } else if (Date.now() - stableSinceMs >= requiredQuietMs) {
        await testEnv.withSecurityRulesDisabled(async (ctx) => {
          await ctx.database().ref(OWN_PROBE_PATH).remove();
        });
        return;
      }
    } else {
      stableSinceMs = Date.now();
    }
    await SLEEP(pollMs);
  }
}

async function seedBase() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.database().ref('/').set(buildBaseSeed());
  });
}

function baseDeviceValues(overrides = {}) {
  return {
    light: true,
    door: false,
    alarm: false,
    motion: false,
    monitoring: true,
    temp: 28,
    hum: 65,
    mode: 'HOME',
    smokePpm: 120,
    smokeAlert: false,
    window: false,
    fan: false,
    ...overrides
  };
}

before(async () => {
  const rules = fs.readFileSync(rulesPath, 'utf8');
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    database: {
      host: DB_HOST,
      port: DB_PORT,
      rules
    }
  });
  await waitForExclusiveEmulatorAccess();
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  await seedBase();
});

describe('Direct Device State, Telemetry (_d) & Events (d_) RTDB Rules Verification (Prompt 03 / CLOUD-B3)', () => {

  describe('1. Extended state/device/values (5 optional keys)', () => {
    it('ALLOW: @DEVICE writes state/device with all 5 new optional keys', async () => {
      const db = dbFor('dev1');
      await assertSucceeds(
        db.ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
          online: true,
          reportedBy: 'dev1',
          receivedAt: SERVER_TS,
          deviceTs: Date.now(),
          values: baseDeviceValues({
            clothesRetracted: true,
            raining: true,
            rainRetractEnabled: true,
            doorBlocked: false,
            longSensors: {
              lightLux: 450.5,
              reedClosed: true,
              rainRaw: 2048,
              rfidReady: true,
              lcdReady: false
            }
          })
        })
      );
    });

    it('ALLOW: @DEVICE writes state/device with 4 boolean keys only (longSensors omitted) and with original 12 keys only', async () => {
      const db = dbFor('dev1');
      await assertSucceeds(
        db.ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
          online: true,
          reportedBy: 'dev1',
          receivedAt: SERVER_TS,
          values: baseDeviceValues({
            clothesRetracted: false,
            raining: false,
            rainRetractEnabled: true,
            doorBlocked: true
          })
        })
      );

      await assertSucceeds(
        db.ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
          online: true,
          reportedBy: 'dev1',
          receivedAt: SERVER_TS,
          values: baseDeviceValues()
        })
      );
    });

    it('DENY: @DEVICE writes wrong types for clothesRetracted, raining, rainRetractEnabled, doorBlocked', async () => {
      const db = dbFor('dev1');
      const invalidCases = [
        { clothesRetracted: 'true' },
        { raining: 1 },
        { rainRetractEnabled: 'yes' },
        { doorBlocked: 0 }
      ];

      for (const badOverride of invalidCases) {
        await assertFails(
          db.ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
            online: true,
            reportedBy: 'dev1',
            receivedAt: SERVER_TS,
            values: baseDeviceValues(badOverride)
          })
        );
      }
    });

    it('DENY: @DEVICE writes invalid longSensors (rainRaw out of range / non-integer, lightLux > 60000, extra key)', async () => {
      const db = dbFor('dev1');
      const invalidLongSensors = [
        { lightLux: 100, reedClosed: true, rainRaw: 4096, rfidReady: true, lcdReady: true },
        { lightLux: 100, reedClosed: true, rainRaw: 12.5, rfidReady: true, lcdReady: true },
        { lightLux: 60001, reedClosed: true, rainRaw: 100, rfidReady: true, lcdReady: true },
        { lightLux: 100, reedClosed: true, rainRaw: 100, extraSensor: true }
      ];

      for (const longSensors of invalidLongSensors) {
        await assertFails(
          db.ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
            online: true,
            reportedBy: 'dev1',
            receivedAt: SERVER_TS,
            values: baseDeviceValues({ longSensors })
          })
        );
      }
    });

    it('DENY: @DEVICE writes unknown key in state/device/values ($other: false)', async () => {
      const db = dbFor('dev1');
      await assertFails(
        db.ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
          online: true,
          reportedBy: 'dev1',
          receivedAt: SERVER_TS,
          values: baseDeviceValues({ distanceCm: 12.5 })
        })
      );
    });

    it('DENY: Member uA cannot write state/device and revoked device dev_revoked cannot write state/device', async () => {
      await assertFails(
        dbFor('uA').ref('homes/home_A001/deviceData/dev_D1001/state/device').set({
          online: true,
          reportedBy: 'uA',
          receivedAt: SERVER_TS,
          values: baseDeviceValues({ raining: false })
        })
      );

      await assertFails(
        dbFor('dev_revoked').ref('homes/home_A001/deviceData/dev_D3001/state/device').set({
          online: true,
          reportedBy: 'dev_revoked',
          receivedAt: SERVER_TS,
          values: baseDeviceValues({ raining: false })
        })
      );
    });
  });

  describe('2. Direct Device Telemetry (_d) & Events (d_)', () => {
    it('ALLOW: @DEVICE writes telemetry/{yyyyMMddHHmm}_d with source=device', async () => {
      const db = dbFor('dev1');
      await assertSucceeds(
        db.ref('homes/home_A001/deviceData/dev_D1001/telemetry/202612021530_d').set({
          source: 'device',
          reportedBy: 'dev1',
          receivedAt: SERVER_TS,
          deviceTs: Date.now(),
          values: {
            temp: 29,
            hum: 64,
            smokePpm: 140
          }
        })
      );
    });

    it('ALLOW: @DEVICE writes events/d_{cloudStream16}_{seq} with source=device', async () => {
      const db = dbFor('dev1');
      await assertSucceeds(
        db.ref('homes/home_A001/deviceData/dev_D1001/events/d_0123456789abcdef_1').set({
          type: 'smoke_detected',
          severity: 'critical',
          stream: '0123456789abcdef',
          seq: 1,
          source: 'device',
          reportedBy: 'dev1',
          receivedAt: SERVER_TS,
          deviceTs: Date.now(),
          detail: 'boot=1;incident=0'
        })
      );
    });
  });

  describe('3. CD-2 Gateway Isolation Intact', () => {
    it('DENY: Member uA writing raining, clothesRetracted, rainRetractEnabled, or doorBlocked to state/gateway/values is rejected', async () => {
      const db = dbFor('uA');
      const forbiddenGatewayFields = [
        { raining: true },
        { clothesRetracted: true },
        { rainRetractEnabled: true },
        { doorBlocked: false }
      ];

      for (const extra of forbiddenGatewayFields) {
        await assertFails(
          db.ref('homes/home_A001/deviceData/dev_D1001/state/gateway').set({
            online: true,
            reportedBy: 'uA',
            receivedAt: SERVER_TS,
            values: {
              light: true,
              door: false,
              alarm: false,
              motion: false,
              monitoring: true,
              mode: 'HOME',
              ...extra
            }
          })
        );
      }
    });
  });
});
