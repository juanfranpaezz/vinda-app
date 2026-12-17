/**
 * Appium selectors for VINDA mobile E2E tests.
 *
 * IMPORTANT — testID attributes:
 * These selectors rely on `testID` props added to React Native components.
 * In Appium, testID maps to:
 *   - Android:  content-desc (accessibility label) → selector format: '~<testID>'
 *   - iOS:      accessibilityIdentifier         → selector format: '~<testID>'
 *
 * The '~' prefix is the WebdriverIO accessibility ID strategy — works on both platforms.
 *
 * If you add a new screen, add its testIDs here AND add the testID prop in the component.
 * Convention: <screen>-<element>-<type>  e.g. "login-email-input", "home-appointments-list"
 */

// ─── Auth Screen ──────────────────────────────────────────────────────────────

export const Auth = {
  emailInput: '~login-email-input',
  passwordInput: '~login-password-input',
  submitButton: '~login-submit-button',
  errorBanner: '~login-error-banner',
  registerLink: '~login-register-link',
} as const;

// ─── Tab Bar (Client) ─────────────────────────────────────────────────────────

export const ClientTabs = {
  home: '~tab-home',
  appointments: '~tab-appointments',
  search: '~tab-search',
  profile: '~tab-profile',
} as const;

// ─── Tab Bar (Professional) ───────────────────────────────────────────────────

export const ProfessionalTabs = {
  agenda: '~tab-prof-agenda',
  clients: '~tab-prof-clients',
  schedule: '~tab-prof-schedule',
  more: '~tab-prof-more',
} as const;

// ─── Home Screen ──────────────────────────────────────────────────────────────

export const HomeScreen = {
  container: '~home-screen',
  greeting: '~home-greeting-text',
  appointmentsList: '~home-appointments-list',
  appointmentItem: '~home-appointment-item',
  bookButton: '~home-book-button',
  notificationsButton: '~home-notifications-button',
} as const;

// ─── Appointments Screen ──────────────────────────────────────────────────────

export const AppointmentsScreen = {
  container: '~appointments-screen',
  list: '~appointments-list',
  appointmentItem: '~appointments-item',
  emptyState: '~appointments-empty-state',
  addPersonalEvent: '~appointments-add-personal-event',
} as const;

// ─── Search / Booking Flow ────────────────────────────────────────────────────

export const SearchScreen = {
  container: '~search-screen',
  searchInput: '~search-input',
  companyCard: '~search-company-card',
} as const;

export const BookingScreen = {
  container: '~booking-screen',
  servicesList: '~booking-services-list',
  serviceItem: '~booking-service-item',
  professionalsList: '~booking-professionals-list',
  professionalItem: '~booking-professional-item',
  slotsList: '~booking-slots-list',
  slotItem: '~booking-slot-item',
  confirmButton: '~booking-confirm-button',
  successScreen: '~booking-success-screen',
} as const;

// ─── Profile Screen ───────────────────────────────────────────────────────────

export const ProfileScreen = {
  container: '~profile-screen',
  nameText: '~profile-name-text',
  emailText: '~profile-email-text',
  logoutButton: '~profile-logout-button',
} as const;

// ─── Professional Agenda ──────────────────────────────────────────────────────

export const ProfAgendaScreen = {
  container: '~prof-agenda-screen',
  list: '~prof-agenda-list',
  appointmentItem: '~prof-agenda-item',
  emptyState: '~prof-agenda-empty',
} as const;

// ─── Utility helpers ──────────────────────────────────────────────────────────

/**
 * Returns the accessibility ID selector string for a given testID.
 * Identical to prefixing with '~', kept here for self-documentation.
 */
export function byTestId(testId: string): string {
  return `~${testId}`;
}

/**
 * Returns an XPath selector for a Text element containing the given string.
 * Useful for assertions when an element doesn't have a testID.
 * Prefer testID selectors for interaction; use this only for assertions.
 */
export function byText(text: string): string {
  // Works for both iOS (XCUIElementTypeStaticText) and Android (android.widget.TextView)
  return `//*[@text="${text}" or @label="${text}" or @name="${text}"]`;
}
