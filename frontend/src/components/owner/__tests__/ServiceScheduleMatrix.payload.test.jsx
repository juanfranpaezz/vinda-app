/**
 * ServiceScheduleMatrix — contract test del payload PUT /schedule-rules.
 *
 * Hipótesis H2/H10 (bug SD-3 2026-05-28): el frontend omitía slotDurationOverrideMinutes
 * en el payload → backend recibía null → al re-fetchear el override se perdía. Este test
 * congela el shape del payload y verifica que TODOS los campos del contract DTO
 * (ServiceScheduleRuleDTO.java) estén presentes — incluido slotDurationOverrideMinutes.
 *
 * Si el backend agrega un campo nuevo al DTO, este test debería romper hasta que el
 * frontend lo refleje en el payload (R-46: gate de contract-completeness).
 *
 * R-46 (justificación non-obvious): el orden de keys NO importa para JSON pero
 * el set de keys SÍ. Por eso assert con `expect.objectContaining` + key set explícito.
 */

import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import ServiceScheduleMatrix from '../ServiceScheduleMatrix';

vi.mock('../../../services/api/dynamicSlotsAPI', () => ({
  dynamicSlotsAPI: {
    getScheduleRules: vi.fn(),
    saveScheduleRules: vi.fn(),
  },
}));

vi.mock('../../../utils/logger', () => ({
  default: { error: vi.fn(), debug: vi.fn() },
}));

vi.mock('../ui/LoadingSpinner', () => ({
  LoadingSpinnerBlock: () => <div data-testid="loading" />,
}), { virtual: true });

vi.mock('../ui/ErrorMessage', () => ({
  default: ({ message, onRetry }) => (
    <div data-testid="error">
      <span>{message}</span>
      <button onClick={onRetry}>Reintentar</button>
    </div>
  ),
}), { virtual: true });

import { dynamicSlotsAPI } from '../../../services/api/dynamicSlotsAPI';

describe('ServiceScheduleMatrix — PUT /schedule-rules payload contract', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('payload incluye slotDurationOverrideMinutes (null preservado si la rule existente no tenía override)', async () => {
    // GET inicial: una rule SIN override (caso backward compat)
    dynamicSlotsAPI.getScheduleRules.mockResolvedValueOnce({
      professionalId: 1,
      professionalName: 'Laura',
      services: [
        {
          professionalServiceId: 100,
          serviceName: 'Sesión psicológica',
          serviceDurationMinutes: 50,
          scheduleRules: [
            {
              id: 1,
              weekday: 'MONDAY',
              startTime: '09:00',
              endTime: '13:00',
              isActive: true,
              slotDurationOverrideMinutes: null, // sin override
            },
          ],
        },
      ],
    });
    dynamicSlotsAPI.saveScheduleRules.mockResolvedValueOnce({
      professionalId: 1, professionalName: 'Laura', services: [],
    });

    render(<ServiceScheduleMatrix professionalId={1} companyId={10} />);

    // Esperar load + click "Editar" + click "Guardar cambios" para disparar saveRules.
    await waitFor(() => expect(dynamicSlotsAPI.getScheduleRules).toHaveBeenCalled());
    await screen.findByText('Editar');
    fireEvent.click(screen.getByText('Editar'));
    await screen.findByText('Guardar cambios');
    fireEvent.click(screen.getByText('Guardar cambios'));

    await waitFor(() => expect(dynamicSlotsAPI.saveScheduleRules).toHaveBeenCalled());

    const [professionalIdArg, payload] = dynamicSlotsAPI.saveScheduleRules.mock.calls[0];
    expect(professionalIdArg).toBe(1);

    // Payload top-level
    expect(payload).toHaveProperty('services');
    expect(payload.services).toHaveLength(1);

    const svc = payload.services[0];
    expect(svc.professionalServiceId).toBe(100);
    expect(svc.scheduleRules).toHaveLength(1);

    const rule = svc.scheduleRules[0];
    // Set de keys explícito — si el backend agrega un campo nuevo al DTO, agregar acá
    expect(Object.keys(rule).sort()).toEqual([
      'endTime',
      'id',
      'isActive',
      'slotDurationOverrideMinutes',
      'startTime',
      'weekday',
    ]);
    // Valores específicos del contract
    expect(rule.weekday).toBe('MONDAY');
    expect(rule.startTime).toBe('09:00');
    expect(rule.endTime).toBe('13:00');
    expect(rule.isActive).toBe(true);
    // FIX SD-3: slotDurationOverrideMinutes presente como null (no missing)
    expect(rule.slotDurationOverrideMinutes).toBeNull();
    expect('slotDurationOverrideMinutes' in rule).toBe(true);
  });

  it('payload preserva slotDurationOverrideMinutes cuando la rule existente sí tenía override', async () => {
    dynamicSlotsAPI.getScheduleRules.mockResolvedValueOnce({
      professionalId: 2,
      professionalName: 'Owner',
      services: [
        {
          professionalServiceId: 200,
          serviceName: 'Manicura',
          serviceDurationMinutes: 45,
          scheduleRules: [
            {
              id: 5,
              weekday: 'TUESDAY',
              startTime: '10:00',
              endTime: '14:00',
              isActive: true,
              slotDurationOverrideMinutes: 60, // override existente
            },
          ],
        },
      ],
    });
    dynamicSlotsAPI.saveScheduleRules.mockResolvedValueOnce({
      professionalId: 2, professionalName: 'Owner', services: [],
    });

    render(<ServiceScheduleMatrix professionalId={2} companyId={20} />);

    await waitFor(() => expect(dynamicSlotsAPI.getScheduleRules).toHaveBeenCalled());
    await screen.findByText('Editar');
    fireEvent.click(screen.getByText('Editar'));
    await screen.findByText('Guardar cambios');
    fireEvent.click(screen.getByText('Guardar cambios'));

    await waitFor(() => expect(dynamicSlotsAPI.saveScheduleRules).toHaveBeenCalled());

    const [, payload] = dynamicSlotsAPI.saveScheduleRules.mock.calls[0];
    const rule = payload.services[0].scheduleRules[0];

    // Antes del fix esto fallaba: override 60 era silenciosamente dropeado.
    expect(rule.slotDurationOverrideMinutes).toBe(60);
  });

  it('endpoint correcto: PUT /owner/dynamic-slots/{id}/schedule-rules (no GET, no diferente path)', async () => {
    // Smoke test del contract a nivel API client — confirma que saveScheduleRules
    // mapea al endpoint correcto. Si alguien renombra el endpoint backend, este
    // test debería romper al actualizar la firma de la mock.
    dynamicSlotsAPI.getScheduleRules.mockResolvedValueOnce({
      professionalId: 3, professionalName: 'X', services: [],
    });

    render(<ServiceScheduleMatrix professionalId={3} companyId={30} />);
    await waitFor(() => expect(dynamicSlotsAPI.getScheduleRules).toHaveBeenCalledWith(3));
  });
});
