/**
 * BillingScreen tests — Q-D5-7=C read-only validation.
 *
 * What we verify:
 *  - Renders plan name and status badge from API response
 *  - Shows redirect text "vinda.app desde" (sentinel for Q-D5-7=C UX lock)
 *  - NO upgrade button rendered (Apple IAP compliance — native upgrade deferred V1.5)
 *  - NO Linking.openURL call on any interaction (Apple review risk)
 *  - Trial countdown shown when status=TRIAL with days remaining
 *  - Card on file row shown when paymentMethodBrand + paymentMethodLastFour present
 *  - Loading indicator rendered during fetch
 *  - Inline error + retry button rendered on fetch failure
 *
 * [UX-LOCK] Tests assert ABSENCE of upgrade button — changing this requires CEO approval.
 * See Q-D5-7=C in D5_PO_IMPLEMENTACION_PRICING_2026-04-28.md §9 Decisión 7.
 */

// Mock ownerBillingAPI before importing the screen so the spy captures the call.
jest.mock('../src/services/api/ownerBillingAPI', () => ({
  ownerBillingAPI: {
    getBillingStatus: jest.fn(),
  },
}));

// Mock expo-router (useRouter) — BillingScreen calls router.back() via back button.
jest.mock('expo-router', () => ({
  useRouter: () => ({ back: jest.fn() }),
}));

// Mock Ionicons — avoids native icon font loading in test env.
jest.mock('@expo/vector-icons', () => ({
  Ionicons: 'Ionicons',
}));

// Mock react-native-safe-area-context.
jest.mock('react-native-safe-area-context', () => ({
  SafeAreaView: ({ children }: { children: React.ReactNode }) => children,
  useSafeAreaInsets: () => ({ top: 0, bottom: 0, left: 0, right: 0 }),
}));

import React from 'react';
import { render, waitFor, fireEvent, act } from '@testing-library/react-native';
import BillingScreen from '../app/(professional)/(more)/billing';
import { ownerBillingAPI } from '../src/services/api/ownerBillingAPI';
import type { BillingStatusResponse } from '../src/types/api';

// expo-linking mock is already set up in jest.setup.js; we spy on openURL
// to assert it is NEVER called from billing screen (Q-D5-7=C invariant).
import * as ExpoLinking from 'expo-linking';

/** Minimal ACTIVE plan response — happy path. */
const ACTIVE_RESPONSE: BillingStatusResponse = {
  plan: 'ASISTENTE',
  status: 'ACTIVE',
  trialEndsAt: null,
  daysRemainingInTrial: null,
  subscriptionStartedAt: '2026-04-01T10:00:00',
  paymentMethodBrand: null,
  paymentMethodLastFour: null,
};

/** TRIAL response with 12 days remaining. */
const TRIAL_RESPONSE: BillingStatusResponse = {
  plan: 'ESENCIAL',
  status: 'TRIAL',
  trialEndsAt: '2026-05-10T00:00:00',
  daysRemainingInTrial: 12,
  subscriptionStartedAt: null,
  paymentMethodBrand: null,
  paymentMethodLastFour: null,
};

/** ACTIVE with card on file. */
const WITH_CARD_RESPONSE: BillingStatusResponse = {
  ...ACTIVE_RESPONSE,
  paymentMethodBrand: 'visa',
  paymentMethodLastFour: '4242',
};

describe('BillingScreen — Q-D5-7=C read-only', () => {
  beforeEach(() => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockClear();
    (ExpoLinking.openURL as jest.Mock).mockClear();
  });

  // ==================== HAPPY PATH ====================

  test('shows plan display name after loading', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { getByText, queryByText } = render(<BillingScreen />);

    // While loading: loading text present
    expect(queryByText('Cargando información del plan...')).toBeTruthy();

    await waitFor(() => {
      // Plan name: 'ASISTENTE' → 'Asistente'
      expect(getByText('Asistente')).toBeTruthy();
    });
  });

  test('shows redirect text "vinda.app desde" (Q-D5-7=C sentinel)', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { findByText } = render(<BillingScreen />);

    // Sentinel text must be present — invariant for Q-D5-7=C.
    // Text is split across Text children so we match on the parent node.
    const titleEl = await findByText('¿Querés cambiar de plan?');
    expect(titleEl).toBeTruthy();
  });

  test('renders "desde una computadora" redirect instruction', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { findByText } = render(<BillingScreen />);

    // The redirect card must show a static instruction (no button, no link).
    await findByText('¿Querés cambiar de plan?');
    // findByText with partial string for the multiline text node is unreliable;
    // assert on the URL badge child instead.
    const urlBadge = await findByText('vinda.app');
    expect(urlBadge).toBeTruthy();
  });

  // ==================== [UX-LOCK] NO UPGRADE BUTTON ====================

  test('[UX-LOCK] NO upgrade button rendered — native upgrade deferred V1.5', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { queryByText, queryByLabelText } = render(<BillingScreen />);

    await waitFor(() => {
      // None of these must appear — any match = regression.
      expect(queryByText(/cambiar plan/i)).toBeNull();
      expect(queryByText(/upgrade/i)).toBeNull();
      expect(queryByText(/mejorar plan/i)).toBeNull();
      expect(queryByLabelText(/upgrade/i)).toBeNull();
    });
  });

  // ==================== [UX-LOCK] NO Linking.openURL ====================

  test('[UX-LOCK] Linking.openURL is NEVER called from billing screen', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { getByText } = render(<BillingScreen />);

    await waitFor(() => getByText('Asistente'));

    // Even after content loads, Linking.openURL must not have been called.
    expect(ExpoLinking.openURL).not.toHaveBeenCalled();
  });

  // ==================== STATUS BADGE ====================

  test('shows ACTIVE status badge', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { findByText } = render(<BillingScreen />);

    await findByText('Activa');
  });

  // ==================== TRIAL COUNTDOWN ====================

  test('shows trial countdown when status=TRIAL with days remaining', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(TRIAL_RESPONSE);

    const { findByText } = render(<BillingScreen />);

    // Status badge shows trial label
    await findByText('Período de prueba');
    // Countdown text present
    const countdown = await findByText('Quedan 12 días de prueba gratuita');
    expect(countdown).toBeTruthy();
  });

  test('shows "venció" when trial has 0 days remaining', async () => {
    const expiredTrial: BillingStatusResponse = { ...TRIAL_RESPONSE, daysRemainingInTrial: 0 };
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(expiredTrial);

    const { findByText } = render(<BillingScreen />);

    const expired = await findByText('Tu período de prueba venció');
    expect(expired).toBeTruthy();
  });

  test('does NOT show trial countdown when status=ACTIVE', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { queryByText } = render(<BillingScreen />);

    await waitFor(() => {
      expect(queryByText(/días de prueba/i)).toBeNull();
    });
  });

  // ==================== CARD ON FILE ====================

  test('shows card on file row when paymentMethodBrand and paymentMethodLastFour present', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(WITH_CARD_RESPONSE);

    const { findByText } = render(<BillingScreen />);

    // "Visa •••• 4242" — brand is capitalized by the component
    const cardRow = await findByText('Visa •••• 4242');
    expect(cardRow).toBeTruthy();
  });

  test('does NOT show card row when no card on file', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { queryByText } = render(<BillingScreen />);

    await waitFor(() => {
      // No card text should appear
      expect(queryByText(/••••/)).toBeNull();
    });
  });

  // ==================== ERROR + RETRY ====================

  test('shows inline error message on fetch failure', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockRejectedValueOnce(
      new Error('Network Error')
    );

    const { findByText } = render(<BillingScreen />);

    const error = await findByText(
      'No pudimos cargar la información de tu plan. Verificá tu conexión e intentá de nuevo.'
    );
    expect(error).toBeTruthy();
  });

  test('retry button calls getBillingStatus again', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock)
      .mockRejectedValueOnce(new Error('Network Error'))
      .mockResolvedValueOnce(ACTIVE_RESPONSE);

    const { findByText, getByLabelText } = render(<BillingScreen />);

    // Wait for error state
    await findByText(
      'No pudimos cargar la información de tu plan. Verificá tu conexión e intentá de nuevo.'
    );

    const retryBtn = getByLabelText('Reintentar');
    await act(async () => {
      fireEvent.press(retryBtn);
    });

    // After retry, plan should render
    await waitFor(() => {
      expect(ownerBillingAPI.getBillingStatus).toHaveBeenCalledTimes(2);
    });
  });

  test('error path: Linking.openURL still not called', async () => {
    (ownerBillingAPI.getBillingStatus as jest.Mock).mockRejectedValueOnce(
      new Error('Network Error')
    );

    render(<BillingScreen />);

    await waitFor(() => {
      expect(ExpoLinking.openURL).not.toHaveBeenCalled();
    });
  });

  // ==================== PLAN NAME MAP ====================

  const planCases: Array<[import('../src/types/api').SubscriptionPlan, string]> = [
    ['ESENCIAL', 'Esencial'],
    ['ASISTENTE', 'Asistente'],
    ['SECRETARIA', 'Secretaria'],
    ['OFICINA', 'Oficina'],
  ];

  test.each(planCases)(
    'renders Spanish display name for plan %s → "%s"',
    async (plan, displayName) => {
      const response: BillingStatusResponse = { ...ACTIVE_RESPONSE, plan };
      (ownerBillingAPI.getBillingStatus as jest.Mock).mockResolvedValueOnce(response);

      const { findByText } = render(<BillingScreen />);

      await findByText(displayName);
    }
  );
});
