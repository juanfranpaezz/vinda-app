/**
 * authAPI tests — focus on contract correctness for endpoints critical to V1:
 * login, refresh, logout, acceptLegal (OR-07).
 *
 * We mock httpClient at module level so we can assert exact URL/body sent
 * without firing real network calls.
 */

// Mock BEFORE importing authAPI so the module captures the mocked httpClient.
jest.mock('../src/services/api/httpClient', () => ({
  httpClient: {
    post: jest.fn(),
    get: jest.fn(),
  },
}));

import { authAPI } from '../src/services/api/authAPI';
import { httpClient } from '../src/services/api/httpClient';

const post = httpClient.post as jest.Mock;
const get = httpClient.get as jest.Mock;

describe('authAPI.acceptLegal — OR-07 Ley 25.326 Art 5.2 contract', () => {
  beforeEach(() => {
    post.mockReset();
    get.mockReset();
  });

  test('POSTs /api/auth/accept-legal with both version fields in body', async () => {
    post.mockResolvedValue({ data: undefined });

    await authAPI.acceptLegal(1, 1);

    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/auth/accept-legal', {
      tosVersion: 1,
      privacyVersion: 1,
    });
  });

  test('passes version numbers through verbatim (no defaulting)', async () => {
    post.mockResolvedValue({ data: undefined });

    // Even if backend ignores them and pins to its own constants, the contract
    // is to send what we are told to send.
    await authAPI.acceptLegal(2, 3);

    expect(post).toHaveBeenCalledWith('/api/auth/accept-legal', {
      tosVersion: 2,
      privacyVersion: 3,
    });
  });

  test('propagates rejection if backend fails', async () => {
    const err = new Error('network down');
    post.mockRejectedValue(err);

    await expect(authAPI.acceptLegal(1, 1)).rejects.toBe(err);
  });
});

describe('authAPI.login / refreshToken / logout contract', () => {
  beforeEach(() => {
    post.mockReset();
  });

  test('login POSTs /api/auth/login with credentials body', async () => {
    post.mockResolvedValue({
      data: { token: 'jwt', refreshToken: 'rt', user: { id: 1 } },
    });

    const data = { email: 'a@b.com', password: 'pw' };
    const res = await authAPI.login(data);

    expect(post).toHaveBeenCalledWith('/api/auth/login', data);
    expect(res.token).toBe('jwt');
  });

  test('refreshToken POSTs /api/auth/refresh with refreshToken in body', async () => {
    post.mockResolvedValue({ data: { token: 't', refreshToken: 'rt2' } });

    await authAPI.refreshToken('old-rt');

    expect(post).toHaveBeenCalledWith('/api/auth/refresh', { refreshToken: 'old-rt' });
  });

  test('logout POSTs /api/auth/logout with refreshToken in body', async () => {
    post.mockResolvedValue({ data: undefined });

    await authAPI.logout('rt-to-revoke');

    expect(post).toHaveBeenCalledWith('/api/auth/logout', { refreshToken: 'rt-to-revoke' });
  });
});

// WAVE-B7 fix CAT08-01/04 (audit 2026-04-25)
describe('authAPI.forgotPassword / resetPassword — password reset contract', () => {
  beforeEach(() => {
    post.mockReset();
  });

  test('forgotPassword POSTs /api/auth/forgot-password with email body', async () => {
    post.mockResolvedValue({ data: undefined });

    await authAPI.forgotPassword('user@example.com');

    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/auth/forgot-password', {
      email: 'user@example.com',
    });
  });

  test('forgotPassword passes email through verbatim (no normalization client-side)', async () => {
    post.mockResolvedValue({ data: undefined });

    await authAPI.forgotPassword('  USER@Example.com  ');

    expect(post).toHaveBeenCalledWith('/api/auth/forgot-password', {
      email: '  USER@Example.com  ',
    });
  });

  test('resetPassword POSTs /api/auth/reset-password with token + newPassword', async () => {
    post.mockResolvedValue({ data: undefined });

    await authAPI.resetPassword('token-abc-123', 'NewSecure123');

    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/auth/reset-password', {
      token: 'token-abc-123',
      newPassword: 'NewSecure123',
    });
  });

  test('forgotPassword propagates network errors', async () => {
    const err = new Error('Network error');
    post.mockRejectedValue(err);

    await expect(authAPI.forgotPassword('a@b.com')).rejects.toBe(err);
  });

  test('resetPassword propagates 400 errors (invalid/expired token)', async () => {
    const err = { response: { status: 400, data: { message: 'Token expirado' } } };
    post.mockRejectedValue(err);

    await expect(authAPI.resetPassword('bad', 'pw12345678')).rejects.toBe(err);
  });
});
