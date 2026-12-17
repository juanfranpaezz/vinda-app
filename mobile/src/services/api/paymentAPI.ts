import { httpClient } from './httpClient';

export interface PaymentPreferenceResponseDTO {
  preferenceId: string;
  /** Full Checkout Pro URL (production). Redirect the user here. */
  initPoint: string;
  /** Checkout Pro URL for sandbox/testing. */
  sandboxInitPoint: string;
  /** Amount charged (deposit or full price). */
  amount: number;
  /** Currency code, e.g. "ARS". */
  currency: string;
  /** Appointment ID this preference belongs to. */
  appointmentId: number;
}

/**
 * Creates a MercadoPago Checkout Pro preference for the given appointment.
 * Returns the init_point URL which the client must visit to complete payment.
 *
 * POST /api/payments/create-preference
 */
export const createPaymentPreference = (
  appointmentId: number,
  companyId: number
): Promise<PaymentPreferenceResponseDTO> =>
  httpClient
    .post<PaymentPreferenceResponseDTO>('/api/payments/create-preference', {
      appointmentId,
      companyId,
    })
    .then((r) => r.data);

export const paymentAPI = {
  createPaymentPreference,
};

export default paymentAPI;
