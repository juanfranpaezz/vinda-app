/**
 * WebdriverIO + Appium configuration for VINDA mobile E2E tests.
 *
 * PREREQUISITES:
 *   - Appium server running: `npm run appium` (or `appium` globally)
 *   - Android: emulator running (AVD Manager or `emulator -avd <name>`)
 *     + ANDROID_HOME env var pointing to Android SDK
 *   - iOS: Simulator running (open Xcode > Devices & Simulators)
 *     + macOS + Xcode required
 *   - Dev build installed on emulator/simulator (see README.md — Expo Go is NOT supported)
 *
 * PLATFORM SELECTION:
 *   npm run test:android   — forces Android
 *   npm run test:ios       — forces iOS
 *   npm run test           — defaults to PLATFORM env var, falls back to android
 */

import type { Options } from '@wdio/types';

const platform = (process.env.PLATFORM ?? 'android').toLowerCase();
const isAndroid = platform === 'android';

// Bundle identifiers from app.json
const ANDROID_APP_PACKAGE = 'app.vinda.mobile';
const IOS_BUNDLE_ID = 'app.vinda.mobile';

/**
 * Path to the dev build APK/IPA.
 * Update this after running `eas build --profile development`.
 *
 * For Android:  set ANDROID_APK_PATH env var, or update the literal below.
 * For iOS:      set IOS_APP_PATH env var, or update the literal below.
 *
 * If you have the app already installed on the emulator/simulator,
 * you can omit the `app` capability and just provide appPackage/bundleId.
 */
const androidAppPath = process.env.ANDROID_APK_PATH ?? './builds/vinda.apk';
const iosAppPath = process.env.IOS_APP_PATH ?? './builds/vinda.app';

const androidCapabilities = {
  platformName: 'Android',
  'appium:automationName': 'UiAutomator2',
  'appium:deviceName': process.env.ANDROID_DEVICE_NAME ?? 'emulator-5554',
  'appium:appPackage': ANDROID_APP_PACKAGE,
  'appium:appActivity': `${ANDROID_APP_PACKAGE}.MainActivity`,
  // Only set app path if file exists — allows testing on pre-installed builds
  ...(process.env.ANDROID_APK_PATH ? { 'appium:app': androidAppPath } : {}),
  'appium:noReset': true,
  'appium:newCommandTimeout': 240,
  'appium:autoGrantPermissions': true,
};

const iosCapabilities = {
  platformName: 'iOS',
  'appium:automationName': 'XCUITest',
  'appium:deviceName': process.env.IOS_DEVICE_NAME ?? 'iPhone 15',
  'appium:platformVersion': process.env.IOS_VERSION ?? '17.0',
  'appium:bundleId': IOS_BUNDLE_ID,
  ...(process.env.IOS_APP_PATH ? { 'appium:app': iosAppPath } : {}),
  'appium:noReset': true,
  'appium:newCommandTimeout': 240,
  'appium:wdaLaunchDelay': 2000,
};

export const config: Options.Testrunner = {
  runner: 'local',

  specs: ['./tests/**/*.test.ts'],

  exclude: [],

  maxInstances: 1,

  capabilities: [isAndroid ? androidCapabilities : iosCapabilities],

  logLevel: 'warn',

  bail: 0,

  waitforTimeout: 15000,

  connectionRetryTimeout: 120000,

  connectionRetryCount: 3,

  services: [
    [
      'appium',
      {
        // Appium is expected to be started separately via `npm run appium`
        // Set to false so WebdriverIO does not try to start/stop it automatically.
        // Change to true if you prefer auto-managed Appium.
        autoStartDetection: true,
        command: 'appium',
        args: {
          address: '127.0.0.1',
          port: 4723,
        },
      },
    ],
  ],

  framework: 'mocha',

  reporters: ['spec'],

  mochaOpts: {
    ui: 'bdd',
    timeout: 90000,
  },

  // Hooks
  before: async (_capabilities, _specs, browser) => {
    // Give the app time to fully render after launch
    await browser.pause(2000);
  },
};
