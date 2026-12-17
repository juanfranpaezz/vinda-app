# VINDA Mobile E2E Tests

End-to-end tests for the VINDA mobile app using **Appium 2** + **WebdriverIO 9**.

---

## Why not Expo Go?

Expo Go is a generic container app — it has its own bundle ID (`host.exp.exponent`), not `app.vinda.mobile`. Appium needs to launch *your* app by its bundle ID to automate it. Running tests against Expo Go would mean controlling the Expo shell, not VINDA.

**The solution: Expo Dev Build** — a standalone binary of VINDA compiled with `expo-dev-client`. It behaves exactly like the production build but loads your local JS bundle. Appium interacts with it directly.

---

## Prerequisites

### All platforms

| Tool | Version | Install |
|------|---------|---------|
| Node.js | >= 18 | https://nodejs.org |
| Appium | 2.x | `npm install -g appium` |
| UiAutomator2 driver | latest | `appium driver install uiautomator2` |
| XCUITest driver | latest | `appium driver install xcuitest` (macOS only) |

### Android

1. **Android SDK** installed (via Android Studio or standalone SDK)
2. **ANDROID_HOME** environment variable pointing to SDK root
3. **Android emulator** running (AVD Manager or `emulator -avd <name> &`)
4. **Dev build APK** installed on the emulator (see "Generate Dev Build" below)

### iOS (macOS only)

1. **Xcode** installed with iOS Simulator
2. **Simulator running** — open Xcode > Devices & Simulators, or: `open -a Simulator`
3. **Dev build .app** installed on the simulator (see "Generate Dev Build" below)

### Backend

The backend must be running at `http://localhost:8080` (or override with `API_URL` env var).

```bash
cd backend && mvn spring-boot:run
```

---

## Generate a Dev Build (one-time setup)

Expo Go does not work with Appium. You need a standalone binary.

### Option A: EAS Build (recommended for CI)

```bash
# Install EAS CLI
npm install -g eas-cli

# Log in
eas login

# Build development client for Android
eas build --profile development --platform android

# Build development client for iOS
eas build --profile development --platform ios
```

Download the artifact and place it in `mobile/e2e/builds/`.

### Option B: Local build (Android only, no Apple account needed)

```bash
cd mobile
npx expo run:android
```

After building, find the APK at:
`mobile/android/app/build/outputs/apk/debug/app-debug.apk`

Copy it to `mobile/e2e/builds/vinda.apk` and set `ANDROID_APK_PATH`:

```bash
export ANDROID_APK_PATH=./builds/vinda.apk
```

### eas.json (add development profile)

Add this to `mobile/eas.json` (create if it doesn't exist):

```json
{
  "build": {
    "development": {
      "developmentClient": true,
      "distribution": "internal",
      "android": {
        "buildType": "apk"
      }
    }
  }
}
```

---

## Install test dependencies

```bash
cd mobile/e2e
npm install
```

---

## Run tests

### Start Appium server (in a separate terminal)

```bash
cd mobile/e2e
npm run appium
# or: appium --log-level info
```

### Run all tests

```bash
# Android (default)
npm test

# Android explicitly
npm run test:android

# iOS (macOS only)
npm run test:ios
```

### Run a specific test file

```bash
npm run test:login
npm run test:appointments
npm run test:booking
```

### Environment variables

| Variable | Default | Description |
|----------|---------|-------------|
| `PLATFORM` | `android` | Target platform (`android` or `ios`) |
| `API_URL` | `http://localhost:8080` | Backend base URL |
| `E2E_CLIENT_EMAIL` | `testclient@vinda.app` | Test client email |
| `E2E_CLIENT_PASSWORD` | `Test1234` | Test client password |
| `E2E_PROF_EMAIL` | `testpro@vinda.app` | Test professional email |
| `E2E_PROF_PASSWORD` | `Test1234` | Test professional password |
| `E2E_SEARCH_TERM` | `Studio` | Search term that returns results |
| `ANDROID_DEVICE_NAME` | `emulator-5554` | Android device/emulator name |
| `ANDROID_APK_PATH` | *(not set)* | Path to APK if installing fresh |
| `IOS_DEVICE_NAME` | `iPhone 15` | iOS simulator name |
| `IOS_VERSION` | `17.0` | iOS version |
| `IOS_APP_PATH` | *(not set)* | Path to .app/.ipa if installing fresh |

---

## Test structure

```
mobile/e2e/
  tests/
    login.test.ts          — Login flow (happy path, wrong password, validation)
    appointments.test.ts   — View appointments list and tap item
    booking.test.ts        — Search → company → service → professional → slots
  helpers/
    auth.ts                — uiLogin(), apiLogin(), uiLogout() helpers
    selectors.ts           — All testID selectors (source of truth)
  wdio.conf.ts             — WebdriverIO + Appium configuration
  tsconfig.json            — TypeScript config for e2e project
  package.json             — E2E-only dependencies
  builds/                  — Place APK/IPA here (gitignored)
  README.md                — This file
```

---

## How to add a new test

1. Create `tests/<feature>.test.ts`
2. Add testID constants to `helpers/selectors.ts`
3. Add `testID="<selector-name>"` props to the relevant React Native components
4. Run `cd mobile && npx tsc --noEmit` to verify the app types still compile

### testID convention

```
<screen>-<element>-<type>
```

Examples:
- `login-email-input`
- `home-appointment-item`
- `booking-confirm-button`

In Appium/WebdriverIO, select by accessibility ID:

```typescript
const element = await driver.$('~login-email-input');
```

The `~` prefix means "accessibility ID" — maps to `testID` on both Android and iOS.

---

## Troubleshooting

### "App not found" error
- Make sure the APK/IPA is installed on the emulator/simulator
- Or set `ANDROID_APK_PATH` / `IOS_APP_PATH` to install automatically on test start

### Element not found (timeout)
- Increase `waitforTimeout` in `wdio.conf.ts`
- Check the `testID` prop is present in the component
- On iOS: verify `accessibilityIdentifier` is set (React Native maps `testID` → `accessibilityIdentifier`)

### Appium connection refused
- Make sure `npm run appium` is running in a separate terminal
- Default port is 4723 — check nothing else is using it

### Tests pass locally but fail in CI
- CI needs a running Android emulator or macOS + Simulator
- Use `appium-doctor` to verify environment: `npx appium-doctor --android` / `--ios`
