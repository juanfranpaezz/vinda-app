/**
 * accountAPI tests — WAVE-B7 fix CAT08-02/03 (audit 2026-04-25).
 * Validates contract with backend AccountDataRightsController.java for
 * Ley 25.326 Arts 14/16 compliance.
 *
 * We mock httpClient so we can assert exact URL/body without real network calls.
 */

jest.mock('../src/services/api/httpClient', () => ({
  httpClient: {
    post: jest.fn(),
    get: jest.fn(),
  },
}));

import { accountAPI } from '../src/services/api/accountAPI';
import { httpClient } from '../src/services/api/httpClient';

const post = httpClient.post as jest.Mock;
const get = httpClient.get as jest.Mock;

describe('accountAPI.exportMyData — Ley 25.326 Art 14 contract', () => {
  beforeEach(() => {
    post.mockReset();
    get.mockReset();
  });

  test('GETs /api/account/export-my-data with no params', async () => {
    get.mockResolvedValue({
      data: {
        exportedAt: '2026-04-25T10:00:00',
        profile: { userId: 1, email: 'a@b.com' },
        appointments: [],
        consentRecords: [],
        roles: [],
      },
    });

    const result = await accountAPI.exportMyData();

    expect(get).toHaveBeenCalledTimes(1);
    expect(get).toHaveBeenCalledWith('/api/account/export-my-data');
    expect(result.profile.email).toBe('a@b.com');
    expect(result.exportedAt).toBe('2026-04-25T10:00:00');
  });

  test('propagates rejection if backend fails', async () => {
    const err = new Error('network down');
    get.mockRejectedValue(err);

    await expect(accountAPI.exportMyData()).rejects.toBe(err);
  });
});

describe('accountAPI.requestAccountDeletion — Ley 25.326 Art 16 contract', () => {
  beforeEach(() => {
    post.mockReset();
  });

  test('POSTs /api/account/delete-request with no body', async () => {
    post.mockResolvedValue({
      data: {
        requestedAt: '2026-04-25T10:00:00',
        scheduledDeleteAt: '2026-05-25T10:00:00',
        message: 'Tu cuenta quedó programada para eliminarse en 30 días.',
      },
    });

    const result = await accountAPI.requestAccountDeletion();

    expect(post).toHaveBeenCalledTimes(1);
    // No body — backend resolves userId from JWT (IDOR-safe)
    expect(post).toHaveBeenCalledWith('/api/account/delete-request');
    expect(result.scheduledDeleteAt).toBe('2026-05-25T10:00:00');
  });

  test('propagates rejection if backend fails', async () => {
    const err = new Error('network down');
    post.mockRejectedValue(err);

    await expect(accountAPI.requestAccountDeletion()).rejects.toBe(err);
  });
});

describe('accountAPI.cancelAccountDeletion — Ley 25.326 Art 16 contract', () => {
  beforeEach(() => {
    post.mockReset();
  });

  test('POSTs /api/account/cancel-delete-request with no body', async () => {
    post.mockResolvedValue({ data: undefined });

    await accountAPI.cancelAccountDeletion();

    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith('/api/account/cancel-delete-request');
  });

  test('returns void even if backend payload is non-empty', async () => {
    post.mockResolvedValue({ data: { unexpected: 'payload' } });

    const result = await accountAPI.cancelAccountDeletion();

    expect(result).toBeUndefined();
  });
});
