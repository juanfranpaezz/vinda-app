/**
 * Auth helpers for VINDA mobile E2E tests.
 *
 * Two approaches:
 *   1. API login (fast) — calls POST /api/auth/login directly, no UI interaction.
 *      Use this when you need an authenticated state and don't care about testing the login screen.
 *   2. UI login (full flow) — drives the login form through Appium.
 *      Use this when the test IS about the login screen itself.
 */

import axios from 'axios';

const API_BASE = process.env.API_URL ?? 'http://localhost:8080';

// Default test credentials — override with env vars in CI
export const TEST_CLIENT = {
  email: process.env.E2E_CLIENT_EMAIL ?? 'testclient@vinda.app',
  password: process.env.E2E_CLIENT_PASSWORD ?? 'Test1234',
};

export const TEST_PROFESSIONAL = {
  email: process.env.E2E_PROF_EMAIL ?? 'testpro@vinda.app',
  password: process.env.E2E_PROF_PASSWORD ?? 'Test1234',
};

export interface AuthTokens {
  accessToken: string;
  refreshToken: string;
  userId: number;
  role: string;
}

/**
 * Performs login via the VINDA REST API.
 * Returns the JWT tokens without touching the UI.
 */
export async function apiLogin(email: string, password: string): Promise<AuthTokens> {
  const response = await axios.post<AuthTokens>(`${API_BASE}/api/auth/login`, {
    email,
    password,
  });
  return response.data;
}

/**
 * Performs login through the UI using Appium.
 * Assumes the app is on the login screen when called.
 * After this function, the app should be on the home screen.
 *
 * Uses testID selectors — see selectors.ts for the full list.
 */
export async function uiLogin(
  driver: WebdriverIO.Browser,
  email: string,
  password: string
): Promise<void> {
  // Wait for login screen to be ready
  const emailInput = await driver.$('~login-email-input');
  await emailInput.waitForDisplayed({ timeout: 15000 });

  // Fill in email
  await emailInput.clearValue();
  await emailInput.setValue(email);

  // Fill in password
  const passwordInput = await driver.$('~login-password-input');
  await passwordInput.clearValue();
  await passwordInput.setValue(password);

  // Dismiss keyboard on iOS (keyboard can cover the button)
  if (driver.capabilities.platformName?.toLowerCase() === 'ios') {
    await driver.hideKeyboard();
  }

  // Tap login button
  const loginButton = await driver.$('~login-submit-button');
  await loginButton.waitForEnabled({ timeout: 5000 });
  await loginButton.click();

  // Wait for home screen to appear (home tab becomes visible)
  const homeTab = await driver.$('~tab-home');
  await homeTab.waitForDisplayed({ timeout: 20000 });
}

/**
 * Logs out by navigating to Profile tab and tapping logout.
 * Use only if the test needs a clean state for the next test.
 */
export async function uiLogout(driver: WebdriverIO.Browser): Promise<void> {
  const profileTab = await driver.$('~tab-profile');
  await profileTab.click();

  // Logout button in profile screen
  const logoutButton = await driver.$('~profile-logout-button');
  await logoutButton.waitForDisplayed({ timeout: 5000 });
  await logoutButton.click();

  // Wait for login screen
  const emailInput = await driver.$('~login-email-input');
  await emailInput.waitForDisplayed({ timeout: 15000 });
}
