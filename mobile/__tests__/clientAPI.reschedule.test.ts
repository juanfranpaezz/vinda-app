/**
 * clientAPI.rescheduleAppointment contract test — WAVE-B7 fix CAT08-05 (audit 2026-04-25).
 *
 * Backend: PATCH /api/client/appointments/{id}/reschedule with AppointmentRescheduleDTO body
 * (startAt + endAt as LocalDateTime ISO strings, no TZ).
 */

jest.mock('../src/services/api/httpClient', () => ({
  httpClient: {
    patch: jest.fn(),
    get: jest.fn(),
    post: jest.fn(),
    put: jest.fn(),
    delete: jest.fn(),
  },
}));

import { clientAPI } from '../src/services/api/clientAPI';
import { httpClient } from '../src/services/api/httpClient';

const patch = httpClient.patch as jest.Mock;

describe('clientAPI.rescheduleAppointment — CAT08-05 contract', () => {
  beforeEach(() => {
    patch.mockReset();
  });

  test('PATCHes /api/client/appointments/{id}/reschedule with startAt + endAt body', async () => {
    patch.mockResolvedValue({
      data: { id: 5, status: 'CONFIRMED', startAt: '2026-05-01T10:00:00' },
    });

    const result = await clientAPI.rescheduleAppointment(5, {
      startAt: '2026-05-01T10:00:00',
      endAt: '2026-05-01T10:45:00',
    });

    expect(patch).toHaveBeenCalledTimes(1);
    expect(patch).toHaveBeenCalledWith('/api/client/appointments/5/reschedule', {
      startAt: '2026-05-01T10:00:00',
      endAt: '2026-05-01T10:45:00',
    });
    expect(result.id).toBe(5);
  });

  test('appointmentId interpolated into URL, not sent as body', async () => {
    patch.mockResolvedValue({ data: { id: 999 } });

    await clientAPI.rescheduleAppointment(999, {
      startAt: '2026-05-01T10:00:00',
      endAt: '2026-05-01T10:45:00',
    });

    expect(patch).toHaveBeenCalledWith(
      '/api/client/appointments/999/reschedule',
      expect.not.objectContaining({ id: 999 })
    );
  });

  test('propagates 409 conflict (slot taken)', async () => {
    const err = { response: { status: 409, data: { message: 'Horario no disponible' } } };
    patch.mockRejectedValue(err);

    await expect(
      clientAPI.rescheduleAppointment(1, {
        startAt: '2026-05-01T10:00:00',
        endAt: '2026-05-01T10:45:00',
      })
    ).rejects.toBe(err);
  });
});
