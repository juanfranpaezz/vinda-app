/**
 * consumerAPI tests — focus on WAVE-B7 fix CAT08-09 (audit 2026-04-25):
 * getConsentHistory contract for Ley 25.326 Art 14 compliance.
 *
 * Mock httpClient at module level so we can assert exact URL.
 */

jest.mock('../src/services/api/httpClient', () => ({
  httpClient: {
    get: jest.fn(),
    post: jest.fn(),
    put: jest.fn(),
    delete: jest.fn(),
  },
}));

import { getConsentHistory } from '../src/services/api/consumerAPI';
import { httpClient } from '../src/services/api/httpClient';

const get = httpClient.get as jest.Mock;

describe('consumerAPI.getConsentHistory — Ley 25.326 Art 14 contract', () => {
  beforeEach(() => {
    get.mockReset();
  });

  test('GETs /api/consumer/links/{linkId}/consents', async () => {
    get.mockResolvedValue({
      data: [
        {
          id: 1,
          linkId: 42,
          action: 'GRANT',
          permissionType: 'allowDirectBooking',
          newValue: true,
          channel: 'IN_APP',
          consentVersion: 'v1',
          recordedAt: '2026-04-20T10:00:00',
        },
      ],
    });

    const result = await getConsentHistory(42);

    expect(get).toHaveBeenCalledTimes(1);
    expect(get).toHaveBeenCalledWith('/api/consumer/links/42/consents');
    expect(result).toHaveLength(1);
    expect(result[0].action).toBe('GRANT');
  });

  test('linkId is interpolated into URL — not sent as query param', async () => {
    get.mockResolvedValue({ data: [] });

    await getConsentHistory(999);

    expect(get).toHaveBeenCalledWith('/api/consumer/links/999/consents');
  });

  test('returns empty array if backend returns empty list', async () => {
    get.mockResolvedValue({ data: [] });

    const result = await getConsentHistory(1);

    expect(result).toEqual([]);
  });

  test('propagates rejection if backend fails (e.g., 403 IDOR guard)', async () => {
    const err = { response: { status: 403 } };
    get.mockRejectedValue(err);

    await expect(getConsentHistory(1)).rejects.toBe(err);
  });
});
