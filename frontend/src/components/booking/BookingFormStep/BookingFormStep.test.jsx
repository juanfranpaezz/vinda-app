/**
 * Tests for BookingFormStep (LF-8 — 2026-04-28)
 *
 * Test strategy:
 *   - parseSchemaToFields: unit tests for each JSON Schema → uiType mapping
 *   - validateFormAnswers: required field validation per uiType
 *   - serializeAnswers: CHECKBOX comma-join, TEXT trim
 *   - Render tests: field types rendered correctly
 *   - Submit: client-side validation, API call shape
 *   - XSS prevention: HTML in schema labels stripped before render
 *   - Skip behavior: onSkip called when API returns null
 *
 * 14 tests covering all uiTypes + validation + XSS + submit + skip.
 */

import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import {
  parseSchemaToFields,
  validateFormAnswers,
  serializeAnswers,
} from './BookingFormStep';

// ── Mock dependencies ──────────────────────────────────────────────────────────

vi.mock('../../../api/publicBookingFormAPI', () => ({
  getActiveBookingForm: vi.fn(),
  submitBookingForm: vi.fn(),
}));

vi.mock('../../ui/LoadingSpinner', () => ({
  LoadingSpinnerBlock: ({ minHeight }) => (
    <div data-testid="loading-spinner" style={{ minHeight }} />
  ),
}));

vi.mock('../../../utils/showToast', () => ({
  showToast: vi.fn(),
}));

vi.mock('../../../utils/logger', () => ({
  default: { warn: vi.fn(), error: vi.fn(), info: vi.fn() },
}));

// DOMPurify is available in jsdom — no mock needed (uses real sanitization)

// ── parseSchemaToFields unit tests ────────────────────────────────────────────

describe('parseSchemaToFields', () => {
  it('T1: null schemaJson → returns []', () => {
    expect(parseSchemaToFields(null)).toEqual([]);
  });

  it('T2: invalid JSON → returns []', () => {
    expect(parseSchemaToFields('{ broken json')).toEqual([]);
  });

  it('T3: schema without properties → returns []', () => {
    const schema = JSON.stringify({ type: 'object' });
    expect(parseSchemaToFields(schema)).toEqual([]);
  });

  it('T4: type=string, no enum → TEXT field', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        nombre: { type: 'string', title: '¿Cómo te llamás?' },
      },
    });
    const fields = parseSchemaToFields(schema);
    expect(fields).toHaveLength(1);
    expect(fields[0]).toMatchObject({ key: 'nombre', uiType: 'TEXT', title: '¿Cómo te llamás?' });
  });

  it('T5: type=string, enum with ≤5 options → RADIO field', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        motivo: {
          type: 'string',
          title: 'Motivo',
          enum: ['primera_vez', 'seguimiento', 'urgencia'],
        },
      },
    });
    const fields = parseSchemaToFields(schema);
    expect(fields[0].uiType).toBe('RADIO');
    expect(fields[0].options).toHaveLength(3);
    expect(fields[0].options[0]).toMatchObject({ value: 'primera_vez', label: 'primera_vez' });
  });

  it('T6: type=string, enum with >5 options → SELECT field', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        pais: {
          type: 'string',
          title: 'País',
          enum: ['arg', 'bra', 'chi', 'uru', 'par', 'bol'],
        },
      },
    });
    const fields = parseSchemaToFields(schema);
    expect(fields[0].uiType).toBe('SELECT');
    expect(fields[0].options).toHaveLength(6);
  });

  it('T7: type=array, items.enum → CHECKBOX field', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        dias: {
          type: 'array',
          title: 'Días disponibles',
          items: { enum: ['lunes', 'martes', 'miercoles'] },
        },
      },
    });
    const fields = parseSchemaToFields(schema);
    expect(fields[0].uiType).toBe('CHECKBOX');
    expect(fields[0].options).toHaveLength(3);
  });

  it('T8: type=boolean → BOOLEAN field', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        acepta: { type: 'boolean', title: '¿Aceptás los términos?' },
      },
    });
    const fields = parseSchemaToFields(schema);
    expect(fields[0].uiType).toBe('BOOLEAN');
  });

  it('T9: type=string, format=date → DATE field', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        fechaNac: { type: 'string', format: 'date', title: 'Fecha de nacimiento' },
      },
    });
    const fields = parseSchemaToFields(schema);
    expect(fields[0].uiType).toBe('DATE');
  });

  it('T10: required array marks fields correctly', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        nombre: { type: 'string', title: 'Nombre' },
        apellido: { type: 'string', title: 'Apellido' },
      },
      required: ['nombre'],
    });
    const fields = parseSchemaToFields(schema);
    const nombre = fields.find((f) => f.key === 'nombre');
    const apellido = fields.find((f) => f.key === 'apellido');
    expect(nombre.required).toBe(true);
    expect(apellido.required).toBe(false);
  });

  it('T11: XSS in schema title — HTML stripped, text preserved', () => {
    const schema = JSON.stringify({
      type: 'object',
      properties: {
        campo: {
          type: 'string',
          // Simulated XSS: <script> tag in owner-defined title
          title: '<script>alert("xss")</script>Nombre del paciente',
        },
      },
    });
    const fields = parseSchemaToFields(schema);
    // DOMPurify strips <script> tag; KEEP_CONTENT=true preserves the text node
    expect(fields[0].title).not.toContain('<script>');
    expect(fields[0].title).toContain('Nombre del paciente');
  });
});

// ── validateFormAnswers unit tests ────────────────────────────────────────────

describe('validateFormAnswers', () => {
  it('T12: required TEXT field empty → error', () => {
    const fields = [{ key: 'nombre', title: 'Nombre', uiType: 'TEXT', required: true }];
    const errors = validateFormAnswers(fields, { nombre: '' });
    expect(errors.nombre).toBeTruthy();
  });

  it('T13: required TEXT field filled → no error', () => {
    const fields = [{ key: 'nombre', title: 'Nombre', uiType: 'TEXT', required: true }];
    const errors = validateFormAnswers(fields, { nombre: 'Juan' });
    expect(errors.nombre).toBeUndefined();
  });

  it('T14: optional field empty → no error', () => {
    const fields = [{ key: 'notas', title: 'Notas', uiType: 'TEXT', required: false }];
    const errors = validateFormAnswers(fields, { notas: '' });
    expect(errors.notas).toBeUndefined();
  });

  it('T15: required RADIO not selected → error', () => {
    const fields = [{ key: 'motivo', title: 'Motivo', uiType: 'RADIO', required: true, options: [] }];
    const errors = validateFormAnswers(fields, {});
    expect(errors.motivo).toBeTruthy();
  });

  it('T16: required CHECKBOX no selection → error', () => {
    const fields = [{ key: 'dias', title: 'Días', uiType: 'CHECKBOX', required: true, options: [] }];
    const errors = validateFormAnswers(fields, { dias: [] });
    expect(errors.dias).toBeTruthy();
  });

  it('T17: required CHECKBOX with selection → no error', () => {
    const fields = [{ key: 'dias', title: 'Días', uiType: 'CHECKBOX', required: true, options: [] }];
    const errors = validateFormAnswers(fields, { dias: ['lunes'] });
    expect(errors.dias).toBeUndefined();
  });

  it('T18: required BOOLEAN not answered → error', () => {
    const fields = [{ key: 'acepta', title: '¿Acepta?', uiType: 'BOOLEAN', required: true }];
    const errors = validateFormAnswers(fields, {});
    expect(errors.acepta).toBeTruthy();
  });

  it('T19: required BOOLEAN answered → no error', () => {
    const fields = [{ key: 'acepta', title: '¿Acepta?', uiType: 'BOOLEAN', required: true }];
    const errors = validateFormAnswers(fields, { acepta: 'true' });
    expect(errors.acepta).toBeUndefined();
  });
});

// ── serializeAnswers unit tests ────────────────────────────────────────────────

describe('serializeAnswers', () => {
  it('T20: TEXT value trimmed', () => {
    const fields = [{ key: 'nombre', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { nombre: '  Juan  ' });
    expect(result[0].answer).toBe('Juan');
  });

  it('T21: CHECKBOX array joined with comma', () => {
    const fields = [{ key: 'dias', uiType: 'CHECKBOX' }];
    const result = serializeAnswers(fields, { dias: ['lunes', 'martes'] });
    expect(result[0].answer).toBe('lunes,martes');
  });

  it('T22: missing value → empty string (not null/undefined)', () => {
    const fields = [{ key: 'campo', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, {});
    expect(result[0].answer).toBe('');
  });

  it('T23: questionId from questionIdMap used when provided', () => {
    const fields = [{ key: 'q1', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q1: 'respuesta' }, { q1: 42 });
    expect(result[0].questionId).toBe(42);
  });

  it('T24: questionId null when not in map (V1 JSON Schema flow)', () => {
    const fields = [{ key: 'q1', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q1: 'respuesta' });
    expect(result[0].questionId).toBeNull();
  });

  // ── Sub-G EJE E14-FIX (2026-05-22): key "q_{id}" extraction ────────────────
  // Gap critico: si el backend manda schema auto-generado con keys "q_3", "q_5"
  // (form viene del wizard, no del schemaJson legacy), el frontend debe extraer
  // el id numérico al questionId para que el routing engine matchee.

  it('T24a: key "q_3" → questionId=3 extraído automáticamente', () => {
    const fields = [{ key: 'q_3', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q_3: 'mi respuesta' });
    expect(result[0].questionId).toBe(3);
    expect(result[0].answer).toBe('mi respuesta');
  });

  it('T24b: key "q_100" → questionId=100 (ids grandes)', () => {
    const fields = [{ key: 'q_100', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q_100: 'ok' });
    expect(result[0].questionId).toBe(100);
  });

  it('T24c: questionIdMap override > extracción automática (prioridad explícita)', () => {
    const fields = [{ key: 'q_3', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q_3: 'x' }, { q_3: 999 });
    // Si el caller provee mapping explícito, gana sobre la extracción regex
    expect(result[0].questionId).toBe(999);
  });

  it('T24d: keys legacy NO "q_<n>" → questionId null (no falso positivo)', () => {
    // Regex anclado /^q_(\d+)$/ — palabras como "q_general", "question1", "name" NO matchean
    const fields = [
      { key: 'q_general', uiType: 'TEXT' },
      { key: 'question1', uiType: 'TEXT' },
      { key: 'nombre_cliente', uiType: 'TEXT' },
      { key: 'qabc', uiType: 'TEXT' },
    ];
    const result = serializeAnswers(fields, {
      q_general: 'a', question1: 'b', nombre_cliente: 'c', qabc: 'd',
    });
    expect(result.every(r => r.questionId === null)).toBe(true);
  });

  it('T24e: CHECKBOX con key "q_5" → questionId extraído + answer comma-joined', () => {
    const fields = [{ key: 'q_5', uiType: 'CHECKBOX' }];
    const result = serializeAnswers(fields, { q_5: ['opcion_a', 'opcion_b'] });
    expect(result[0].questionId).toBe(5);
    expect(result[0].answer).toBe('opcion_a,opcion_b');
  });

  // ── FIX-INT2 (E-02 2026-05-22): Number overflow defense ──────────────────
  // Sin Number.isSafeInteger, "q_999999999999999999" (18 dígitos) parseaba a un valor
  // truncado distinto del original → questionId distorsionado enviado al backend.

  it('T24f-FIX-INT2: key "q_999999999999999999" (18 dígitos, fuera de safe-integer) → questionId=null', () => {
    const fields = [{ key: 'q_999999999999999999', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q_999999999999999999: 'algo' });
    // Sin el fix: questionId = 1000000000000000000 (truncado, distinto del original).
    // Con el fix: questionId = null (fuera de safe-integer → no enviamos basura al backend).
    expect(result[0].questionId).toBeNull();
    expect(result[0].answer).toBe('algo');
  });

  it('T24g-FIX-INT2: key "q_5" (digit único, dentro de safe-integer) → questionId=5 OK (no regresión)', () => {
    const fields = [{ key: 'q_5', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q_5: 'mi respuesta' });
    expect(result[0].questionId).toBe(5);
    expect(Number.isSafeInteger(result[0].questionId)).toBe(true);
  });

  it('T24h-FIX-INT2: key "q_9007199254740991" (Number.MAX_SAFE_INTEGER) → questionId extraído OK (boundary inclusive)', () => {
    const fields = [{ key: 'q_9007199254740991', uiType: 'TEXT' }];
    const result = serializeAnswers(fields, { q_9007199254740991: 'borde' });
    expect(result[0].questionId).toBe(9007199254740991);
  });
});

// ── Render tests (with API mocking) ───────────────────────────────────────────

describe('BookingFormStep render', () => {
  let BookingFormStep;
  let getActiveBookingForm;
  let submitBookingForm;

  beforeEach(async () => {
    // Dynamic import after mocks are set up
    const mod = await import('./BookingFormStep');
    BookingFormStep = mod.default;
    const apiMod = await import('../../../api/publicBookingFormAPI');
    getActiveBookingForm = apiMod.getActiveBookingForm;
    submitBookingForm = apiMod.submitBookingForm;
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  const SIMPLE_SCHEMA = JSON.stringify({
    type: 'object',
    properties: {
      motivo: { type: 'string', title: '¿Cuál es el motivo?', enum: ['primera_vez', 'seguimiento'] },
    },
    required: ['motivo'],
  });

  it('T25: calls onSkip when API returns null (no active form)', async () => {
    getActiveBookingForm.mockResolvedValueOnce(null);
    const onSkip = vi.fn();
    const onComplete = vi.fn();

    render(
      <BookingFormStep
        companyUsername="test-company"
        onComplete={onComplete}
        onSkip={onSkip}
      />
    );

    await waitFor(() => {
      expect(onSkip).toHaveBeenCalledOnce();
    });
    expect(onComplete).not.toHaveBeenCalled();
  });

  it('T26: renders RADIO field when schema has enum with ≤5 options', async () => {
    getActiveBookingForm.mockResolvedValueOnce({
      id: 1,
      schemaJson: SIMPLE_SCHEMA,
    });
    const onSkip = vi.fn();
    const onComplete = vi.fn();

    render(
      <BookingFormStep
        companyUsername="test-company"
        onComplete={onComplete}
        onSkip={onSkip}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('¿Cuál es el motivo?')).toBeInTheDocument();
    });

    // RADIO inputs should be rendered
    const radios = screen.getAllByRole('radio');
    expect(radios).toHaveLength(2);
    expect(screen.getByLabelText(/primera_vez/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/seguimiento/i)).toBeInTheDocument();
  });

  it('T27: validation error shown when required RADIO not selected on submit', async () => {
    getActiveBookingForm.mockResolvedValueOnce({
      id: 1,
      schemaJson: SIMPLE_SCHEMA,
    });
    const onSkip = vi.fn();
    const onComplete = vi.fn();

    render(
      <BookingFormStep
        companyUsername="test-company"
        onComplete={onComplete}
        onSkip={onSkip}
      />
    );

    await waitFor(() => screen.getByText('¿Cuál es el motivo?'));

    // Submit without selecting anything
    fireEvent.click(screen.getByRole('button', { name: /continuar/i }));

    await waitFor(() => {
      expect(screen.getByRole('alert')).toBeInTheDocument();
    });
    expect(onComplete).not.toHaveBeenCalled();
  });

  it('T28: successful submit calls onComplete with routing result', async () => {
    const mockRoutingResult = {
      matched: true,
      resolvedProfessionalId: 5,
      resolvedProfessionalName: 'Laura',
      submissionId: 99,
    };
    getActiveBookingForm.mockResolvedValueOnce({
      id: 1,
      schemaJson: SIMPLE_SCHEMA,
    });
    submitBookingForm.mockResolvedValueOnce(mockRoutingResult);

    const onComplete = vi.fn();
    const onSkip = vi.fn();

    render(
      <BookingFormStep
        companyUsername="test-company"
        onComplete={onComplete}
        onSkip={onSkip}
      />
    );

    await waitFor(() => screen.getByText('¿Cuál es el motivo?'));

    // Select an option
    fireEvent.click(screen.getByLabelText(/primera_vez/i));

    // Submit
    fireEvent.click(screen.getByRole('button', { name: /continuar/i }));

    await waitFor(() => {
      expect(onComplete).toHaveBeenCalledWith(mockRoutingResult);
    });

    // Verify the API was called with correct shape
    expect(submitBookingForm).toHaveBeenCalledWith(
      'test-company',
      1,
      expect.arrayContaining([
        expect.objectContaining({ answer: 'primera_vez' }),
      ])
    );
  });

  it('T29: XSS — HTML in schema title is NOT rendered as innerHTML (text only)', async () => {
    const xssSchema = JSON.stringify({
      type: 'object',
      properties: {
        campo: {
          type: 'string',
          title: '<img src=x onerror="window.__XSS_EXECUTED=true">Nombre',
        },
      },
      required: ['campo'],
    });

    getActiveBookingForm.mockResolvedValueOnce({ id: 1, schemaJson: xssSchema });
    const onSkip = vi.fn();
    const onComplete = vi.fn();

    render(
      <BookingFormStep
        companyUsername="test-company"
        onComplete={onComplete}
        onSkip={onSkip}
      />
    );

    await waitFor(() => screen.getByText(/Nombre/));

    // The XSS payload must NOT execute (no img element injected)
    expect(document.querySelector('img[onerror]')).toBeNull();
    // The global sentinel must NOT be set
    expect(window.__XSS_EXECUTED).toBeUndefined();
  });
});
