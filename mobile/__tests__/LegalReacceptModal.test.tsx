/**
 * LegalReacceptModal tests — OR-07 blocking modal.
 *
 * What we verify:
 *  - Renders title + body when visible
 *  - Confirm button disabled until checkbox is checked
 *  - Pressing Confirm calls authAPI.acceptLegal then onAccepted
 *  - Hardware back button is intercepted (Android, returns true = consumed)
 *
 * Why these checks matter: legal compliance — a regression that allows a user
 * to bypass the modal violates Ley 25.326 Art 5.2 consent capture.
 */

// Mock authAPI BEFORE importing the component so the spy captures the call.
jest.mock('../src/services/api/authAPI', () => ({
  authAPI: {
    acceptLegal: jest.fn(() => Promise.resolve()),
  },
}));

import React from 'react';
import { Text, BackHandler } from 'react-native';
import { render, fireEvent, waitFor, act } from '@testing-library/react-native';
import LegalReacceptModal from '../src/components/legal/LegalReacceptModal';
import { authAPI } from '../src/services/api/authAPI';

describe('LegalReacceptModal — OR-07 blocking behavior', () => {
  beforeEach(() => {
    (authAPI.acceptLegal as jest.Mock).mockClear();
  });

  test('renders title and confirmation copy when visible', () => {
    const { getByText } = render(
      <LegalReacceptModal visible={true} onAccepted={jest.fn()} />
    );

    expect(getByText('Actualización de documentos legales')).toBeTruthy();
    // Use a substring match — body uses inline links so getByText('Confirmar y continuar') is the button label
    expect(getByText('Confirmar y continuar')).toBeTruthy();
  });

  test('Confirm button is disabled until checkbox is checked', () => {
    const onAccepted = jest.fn();
    const { getByLabelText } = render(
      <LegalReacceptModal visible={true} onAccepted={onAccepted} />
    );

    const confirmBtn = getByLabelText('Confirmar y continuar');
    // Pressing while disabled must NOT call authAPI nor onAccepted
    fireEvent.press(confirmBtn);
    expect(authAPI.acceptLegal).not.toHaveBeenCalled();
    expect(onAccepted).not.toHaveBeenCalled();
  });

  test('after checking checkbox, Confirm calls acceptLegal then onAccepted', async () => {
    const onAccepted = jest.fn();
    const { getByLabelText } = render(
      <LegalReacceptModal visible={true} onAccepted={onAccepted} />
    );

    const checkbox = getByLabelText('Acepto los Términos y la Política de Privacidad');
    fireEvent.press(checkbox);

    // Yield once so the haptics promise + setState resolves
    await act(async () => {
      await Promise.resolve();
    });

    const confirmBtn = getByLabelText('Confirmar y continuar');
    fireEvent.press(confirmBtn);

    await waitFor(
      () => expect(authAPI.acceptLegal).toHaveBeenCalledTimes(1),
      { timeout: 3000 }
    );
    // Versions pinned by component to CURRENT_TOS_VERSION = 1 / CURRENT_PRIVACY_VERSION = 2
    // (PP bumped to v2 in Wave B9 NEW-02 hotfix 2026-04-25 — forces re-acceptance via 412 modal)
    expect(authAPI.acceptLegal).toHaveBeenCalledWith(1, 2);

    await waitFor(
      () => expect(onAccepted).toHaveBeenCalledTimes(1),
      { timeout: 3000 }
    );
  }, 10000);

  test('registers Android hardware back handler when visible (OR-07 non-dismissible)', () => {
    const addSpy = jest.spyOn(BackHandler, 'addEventListener');

    render(<LegalReacceptModal visible={true} onAccepted={jest.fn()} />);

    // Component MUST install a hardwareBackPress listener while visible
    const calls = addSpy.mock.calls.filter((c) => c[0] === 'hardwareBackPress');
    expect(calls.length).toBeGreaterThanOrEqual(1);
    // The handler must return true (consumed = no dismiss)
    const handler = calls[0][1] as () => boolean;
    expect(handler()).toBe(true);

    addSpy.mockRestore();
  });

  test('does not register back handler when invisible', () => {
    const addSpy = jest.spyOn(BackHandler, 'addEventListener');
    const before = addSpy.mock.calls.filter((c) => c[0] === 'hardwareBackPress').length;

    render(<LegalReacceptModal visible={false} onAccepted={jest.fn()} />);

    const after = addSpy.mock.calls.filter((c) => c[0] === 'hardwareBackPress').length;
    expect(after).toBe(before);

    addSpy.mockRestore();
  });
});
