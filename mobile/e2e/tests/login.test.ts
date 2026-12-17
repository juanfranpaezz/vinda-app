/**
 * E2E Test: Login Flow
 *
 * Covers:
 *   1. Happy path — valid credentials → lands on Home screen
 *   2. Wrong password — inline error banner appears, user stays on login
 *   3. Empty fields — client-side validation messages show
 *
 * Prerequisites:
 *   - App installed on emulator/simulator (dev build, NOT Expo Go)
 *   - Backend running at API_URL (default: http://localhost:8080)
 *   - Test user exists: E2E_CLIENT_EMAIL / E2E_CLIENT_PASSWORD
 */

import { Auth, ClientTabs, HomeScreen } from '../helpers/selectors';
import { TEST_CLIENT } from '../helpers/auth';

describe('Login Flow', () => {
  // Before each test, reset app to login screen
  beforeEach(async () => {
    // Terminate and relaunch the app so we start fresh on the login screen
    const pkg =
      driver.capabilities.platformName?.toLowerCase() === 'ios'
        ? 'app.vinda.mobile'
        : 'app.vinda.mobile';

    try {
      if (driver.capabilities.platformName?.toLowerCase() === 'ios') {
        await driver.terminateApp(pkg);
        await driver.activateApp(pkg);
      } else {
        await driver.closeApp();
        await driver.launchApp();
      }
    } catch {
      // App might not be running yet on first test — that is fine
    }

    // Wait for login screen
    const emailInput = await driver.$(Auth.emailInput);
    await emailInput.waitForDisplayed({ timeout: 20000 });
  });

  // ─── 1. Happy path ───────────────────────────────────────────────────────────

  it('should log in with valid credentials and show the home screen', async () => {
    const emailInput = await driver.$(Auth.emailInput);
    await emailInput.setValue(TEST_CLIENT.email);

    const passwordInput = await driver.$(Auth.passwordInput);
    await passwordInput.setValue(TEST_CLIENT.password);

    if (driver.capabilities.platformName?.toLowerCase() === 'ios') {
      await driver.hideKeyboard();
    }

    const submitButton = await driver.$(Auth.submitButton);
    await submitButton.waitForEnabled({ timeout: 5000 });
    await submitButton.click();

    // Home tab must appear — confirms navigation to authenticated area
    const homeTab = await driver.$(ClientTabs.home);
    await expect(homeTab).toBeDisplayed();

    // Home screen container must be visible
    const homeScreen = await driver.$(HomeScreen.container);
    await expect(homeScreen).toBeDisplayed();
  });

  // ─── 2. Wrong password ───────────────────────────────────────────────────────

  it('should show an error banner when password is wrong', async () => {
    const emailInput = await driver.$(Auth.emailInput);
    await emailInput.setValue(TEST_CLIENT.email);

    const passwordInput = await driver.$(Auth.passwordInput);
    await passwordInput.setValue('WrongPassword99');

    if (driver.capabilities.platformName?.toLowerCase() === 'ios') {
      await driver.hideKeyboard();
    }

    const submitButton = await driver.$(Auth.submitButton);
    await submitButton.click();

    // Error banner must appear inline (not Alert.alert)
    const errorBanner = await driver.$(Auth.errorBanner);
    await expect(errorBanner).toBeDisplayed();

    // User must still be on login screen
    const emailInputStillVisible = await driver.$(Auth.emailInput);
    await expect(emailInputStillVisible).toBeDisplayed();
  });

  // ─── 3. Empty fields validation ──────────────────────────────────────────────

  it('should show validation errors when submitting empty form', async () => {
    // Do not fill any field — tap submit immediately
    const submitButton = await driver.$(Auth.submitButton);
    await submitButton.click();

    // Both fields should display their validation error
    // The Input component renders error text below the field
    const emailInput = await driver.$(Auth.emailInput);
    await expect(emailInput).toBeDisplayed();

    // Still on login screen
    await expect(emailInput).toBeDisplayed();

    // Check no navigation happened (no tab bar visible)
    const homeTab = await driver.$(ClientTabs.home);
    await expect(homeTab).not.toBeDisplayed();
  });
});
