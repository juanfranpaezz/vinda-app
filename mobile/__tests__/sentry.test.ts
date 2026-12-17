/**
 * Sentry init tests — verifies WAVE B8 M14-03 contract.
 *
 * What we verify:
 *  - initSentry without DSN: no-op, returns false
 *  - initSentry with DSN: calls Sentry.init exactly once
 *  - Idempotency: calling twice with valid DSN initializes only once
 *  - PII scrubber redacts Authorization, refresh tokens, email, phone, fullName
 *  - beforeSend never throws even on malformed events (defensive)
 *
 * Pattern: each test resetModules() so the sentry.ts module-level constant
 * SENTRY_DSN re-reads process.env. After resetModules, we re-acquire BOTH the
 * sentry module under test AND the @sentry/react-native mock module (their jest.fn
 * instances are recreated in the new module registry).
 */

jest.mock('@sentry/react-native', () => ({
  init: jest.fn(),
  wrap: jest.fn((c) => c),
}));

const originalEnv = { ...process.env };

interface SentryMock {
  init: jest.Mock;
  wrap: jest.Mock;
}

interface SentryModule {
  initSentry: () => boolean;
  wrapRoot: <T>(c: T) => T;
  __isInitialized: () => boolean;
  __resetForTests: () => void;
}

/**
 * Re-acquire mock + module-under-test after a resetModules() so both share
 * the SAME registry. Without this, the sentry module would import the original
 * mock instances while our test holds references to stale ones.
 */
function freshLoad(): { mock: SentryMock; mod: SentryModule } {
  const mock = require('@sentry/react-native') as SentryMock;
  const mod = require('../src/services/monitoring/sentry') as SentryModule;
  return { mock, mod };
}

afterAll(() => {
  process.env = originalEnv;
});

describe('Sentry monitoring — DSN gate', () => {
  beforeEach(() => {
    jest.resetModules();
    delete process.env.EXPO_PUBLIC_SENTRY_DSN;
    delete process.env.APP_ENV;
  });

  test('initSentry returns false when no DSN configured', () => {
    const { mock, mod } = freshLoad();
    expect(mod.initSentry()).toBe(false);
    expect(mock.init).not.toHaveBeenCalled();
  });

  test('wrapRoot returns identity component when not initialized', () => {
    const { mod } = freshLoad();
    const Comp = () => null;
    expect(mod.wrapRoot(Comp)).toBe(Comp);
  });
});

describe('Sentry monitoring — with DSN configured', () => {
  beforeEach(() => {
    jest.resetModules();
    process.env.EXPO_PUBLIC_SENTRY_DSN = 'https://abc@example.ingest.sentry.io/12345';
    process.env.APP_ENV = 'production';
  });

  test('initSentry returns true and calls Sentry.init once', () => {
    const { mock, mod } = freshLoad();
    mod.__resetForTests();
    const res = mod.initSentry();
    expect(res).toBe(true);
    expect(mock.init).toHaveBeenCalledTimes(1);
    expect(mod.__isInitialized()).toBe(true);
  });

  test('initSentry is idempotent (second call no-op)', () => {
    const { mock, mod } = freshLoad();
    mod.__resetForTests();
    mod.initSentry();
    mod.initSentry();
    expect(mock.init).toHaveBeenCalledTimes(1);
  });

  test('beforeSend redacts Authorization headers + sensitive fields', () => {
    const { mock, mod } = freshLoad();
    mod.__resetForTests();
    mod.initSentry();
    const cfg = mock.init.mock.calls[0][0];
    const beforeSend = cfg.beforeSend;
    expect(typeof beforeSend).toBe('function');

    const event = {
      request: {
        headers: {
          Authorization: 'Bearer SECRET_TOKEN',
          'Content-Type': 'application/json',
        },
      },
      breadcrumbs: [
        { data: { token: 'leak-jwt', refreshToken: 'leak-rt', other: 'kept' } },
      ],
      user: { id: 'user-7', email: 'leak@example.com', username: 'leak' },
      extra: {
        email: 'leak@example.com',
        phone: '+5491150000000',
        fullName: 'Test User',
        appointmentId: 42,
      },
    };

    const out = beforeSend(event);
    expect(out.request.headers.Authorization).toBe('[REDACTED]');
    expect(out.request.headers['Content-Type']).toBe('application/json');
    expect(out.breadcrumbs[0].data.token).toBe('[REDACTED]');
    expect(out.breadcrumbs[0].data.refreshToken).toBe('[REDACTED]');
    expect(out.breadcrumbs[0].data.other).toBe('kept');
    expect(out.user).toEqual({ id: 'user-7' });
    expect(out.extra.email).toBe('[REDACTED]');
    expect(out.extra.phone).toBe('[REDACTED]');
    expect(out.extra.fullName).toBe('[REDACTED]');
    expect(out.extra.appointmentId).toBe(42);
  });

  test('beforeSend never throws on malformed event', () => {
    const { mock, mod } = freshLoad();
    mod.__resetForTests();
    mod.initSentry();
    const cfg = mock.init.mock.calls[0][0];
    const beforeSend = cfg.beforeSend;
    expect(() => beforeSend({})).not.toThrow();
    expect(() => beforeSend({ request: null })).not.toThrow();
    expect(() => beforeSend({ user: null })).not.toThrow();
    expect(() => beforeSend({ extra: null })).not.toThrow();
  });

  test('wrapRoot wraps component once initialized', () => {
    const { mock, mod } = freshLoad();
    mod.__resetForTests();
    mod.initSentry();
    const Comp = () => null;
    mod.wrapRoot(Comp);
    expect(mock.wrap).toHaveBeenCalledTimes(1);
  });
});
