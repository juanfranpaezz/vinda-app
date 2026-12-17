/**
 * BookingFormStep — LF-8 Conditional forms client step (2026-04-28).
 *
 * Renders a dynamic form based on a JSON Schema draft-07 loaded from the backend.
 * Sits BEFORE the slot picker in the booking flow. Skipped automatically when:
 *   - The company has no active form (getActiveBookingForm returns null).
 *   - skipIfHasHistory applies (backend returns 204 — client is recurring).
 *
 * Flow:
 *   1. Mount → fetch form via getActiveBookingForm(companyUsername).
 *   2. If null → call onSkip() immediately (no form needed).
 *   3. If form exists → parse schemaJson → render questions.
 *   4. Client fills answers → client-side validation on submit.
 *   5. Submit → POST to backend → routing result.
 *   6. Call onComplete(routingResult) so the flow can pre-filter the slot picker.
 *
 * JSON Schema field → UI element mapping:
 *   type=string, no enum, no format  → TEXT (textarea if maxLength > 100, else input)
 *   type=string, enum present        → RADIO (≤5 options) or SELECT (>5 options)
 *   type=array, items.enum present   → CHECKBOX (multi-select)
 *   type=boolean                     → BOOLEAN (radio Si/No)
 *   type=string, format=date         → DATE (date input)
 *
 * XSS constraints:
 *   - Question titles from schemaJson are rendered as text content ({question.title}),
 *     NEVER as innerHTML. The owner writes the schema — but defense-in-depth is applied.
 *   - User answers (text inputs) are submitted as plain strings, never rendered as HTML.
 *   - sanitizeSchemaText() strips any HTML from question labels before render (belt+suspenders).
 *
 * Accessibility:
 *   - Each field has a visible <label> with htmlFor matching input id.
 *   - Required fields marked with aria-required="true".
 *   - Error messages linked via aria-describedby.
 *   - Submit button disabled during loading/submitting with aria-busy feedback.
 */
import React, { useState, useEffect, useCallback, useId } from 'react';
import DOMPurify from 'dompurify';
import { getActiveBookingForm, submitBookingForm } from '../../../api/publicBookingFormAPI';
import { LoadingSpinnerBlock } from '../../ui/LoadingSpinner';
import { showToast } from '../../../utils/showToast';
import logger from '../../../utils/logger';
import './BookingFormStep.css';

// ── XSS: strip ALL HTML from schema-provided text (titles, descriptions, option labels).
// The schema is owner-defined (trusted source), but we apply defense-in-depth.
// DOMPurify with ALLOWED_TAGS=[] strips every tag, returning plain text.
const sanitizeSchemaText = (raw) => {
  if (!raw || typeof raw !== 'string') return '';
  // ALLOWED_TAGS: [] = strip all HTML tags, keep plain text only.
  // This is intentionally more restrictive than sanitizeServiceInfoHtml (which allows <b>, <p> etc.)
  // because question labels should always be plain text — no rich text rendering.
  return DOMPurify.sanitize(raw, { ALLOWED_TAGS: [], KEEP_CONTENT: true });
};

// Maximum number of enum options before switching RADIO → SELECT.
// [UX-LOCK] 5 options threshold for RADIO vs SELECT — usability: 5+ radio buttons
// is cognitively overloaded on mobile. Configurable per-schema via x-uiType V1.5.
const RADIO_MAX_OPTIONS = 5;

/**
 * Parse a JSON Schema draft-07 string into an ordered array of field descriptors.
 *
 * Returns [] on parse error (schema invalid) — caller renders empty form.
 * Each field descriptor:
 *   { key, title, description, type, uiType, options, required, order }
 *
 * uiType values: 'TEXT' | 'TEXTAREA' | 'RADIO' | 'SELECT' | 'CHECKBOX' | 'BOOLEAN' | 'DATE'
 *
 * Non-obvious: JSON Schema has no guaranteed property order. We try to preserve insertion
 * order (modern V8 preserves string key insertion order in objects). For schemas with
 * explicit ordering, the owner should use consistent property ordering in the JSON.
 *
 * @param {string} schemaJson - Raw JSON Schema draft-07 string
 * @returns {Array<Object>} Ordered array of field descriptors
 */
export const parseSchemaToFields = (schemaJson) => {
  if (!schemaJson) return [];
  let schema;
  try {
    schema = JSON.parse(schemaJson);
  } catch {
    logger.warn('[BookingFormStep] Failed to parse schemaJson', schemaJson);
    return [];
  }

  const properties = schema.properties;
  if (!properties || typeof properties !== 'object') return [];

  const required = Array.isArray(schema.required) ? schema.required : [];

  return Object.entries(properties).map(([key, def], index) => {
    const title = sanitizeSchemaText(def.title || key);
    const description = sanitizeSchemaText(def.description || '');
    const isRequired = required.includes(key);

    let uiType = 'TEXT';
    let options = [];

    if (def.type === 'boolean') {
      uiType = 'BOOLEAN';
    } else if (def.type === 'string' && def.format === 'date') {
      uiType = 'DATE';
    } else if (def.type === 'string' && Array.isArray(def.enum) && def.enum.length > 0) {
      const sanitizedOptions = def.enum.map((v) => ({
        value: String(v),
        label: sanitizeSchemaText(def.enumLabels?.[v] || String(v)),
      }));
      options = sanitizedOptions;
      // [UX-LOCK] RADIO for ≤5 options, SELECT for >5 — cognitive load threshold
      uiType = sanitizedOptions.length <= RADIO_MAX_OPTIONS ? 'RADIO' : 'SELECT';
    } else if (def.type === 'array' && def.items && Array.isArray(def.items.enum)) {
      options = def.items.enum.map((v) => ({
        value: String(v),
        label: sanitizeSchemaText(def.items.enumLabels?.[v] || String(v)),
      }));
      uiType = 'CHECKBOX';
    } else if (def.type === 'string' && (def.maxLength > 100 || def['x-uiType'] === 'TEXTAREA')) {
      uiType = 'TEXTAREA';
    } else {
      uiType = 'TEXT';
    }

    return { key, title, description, uiType, options, required: isRequired, order: index };
  });
};

/**
 * Validate form answers against field descriptors.
 * Returns a map of { fieldKey: errorMessage } for invalid fields.
 * Empty map = valid, proceed to submit.
 *
 * @param {Array<Object>} fields - Parsed field descriptors from parseSchemaToFields
 * @param {Object} values - Map of { fieldKey: value } (string or string[])
 * @returns {Object} Map of validation errors
 */
export const validateFormAnswers = (fields, values) => {
  const errors = {};

  fields.forEach(({ key, title, uiType, required }) => {
    if (!required) return; // Optional fields: no validation needed

    const val = values[key];
    const displayName = title || key;

    if (uiType === 'CHECKBOX') {
      // CHECKBOX: must have at least one selection
      if (!Array.isArray(val) || val.length === 0) {
        errors[key] = `Por favor seleccioná al menos una opción para "${displayName}".`;
      }
    } else if (uiType === 'BOOLEAN') {
      // BOOLEAN: must be "true" or "false" (radio selected)
      if (val !== 'true' && val !== 'false') {
        errors[key] = `Por favor respondé "${displayName}".`;
      }
    } else {
      // TEXT, TEXTAREA, DATE, RADIO, SELECT
      if (!val || (typeof val === 'string' && val.trim() === '')) {
        errors[key] = `"${displayName}" es obligatorio.`;
      }
    }
  });

  return errors;
};

/**
 * Serialize validated form values into the FormSubmitDTO.answers format.
 * CHECKBOX values are joined with comma (backend splits on comma for MULTI_CHOICE).
 *
 * EJE E14-FIX (Sub-G 2026-05-22): si la field key viene en formato "q_{id}" (form
 * auto-generado desde wizard entities en backend), extraemos el ID numérico al
 * questionId. Sin esto, el routing engine (FormRoutingEngineImpl.buildAnswerMap)
 * descarta el answer porque questionId=null → routing nunca matchea → filtros
 * filteredServiceIds/filteredProfessionalIds quedan null → flujo Laura roto en silencio.
 *
 * Fallback al questionIdMap externo para schemas legacy donde keys son nombres
 * arbitrarios ("nombre_cliente", "edad", etc.) y el caller proveía el mapeo.
 *
 * @param {Array<Object>} fields - Parsed field descriptors
 * @param {Object} values - Form values map
 * @param {Object} questionIdMap - Map of { fieldKey: questionId } (fallback para legacy)
 * @returns {Array<{questionId: number|null, answer: string}>}
 */
export const serializeAnswers = (fields, values, questionIdMap = {}) => {
  return fields.map(({ key, uiType }) => {
    let answer = values[key] ?? '';
    if (uiType === 'CHECKBOX') {
      answer = Array.isArray(answer) ? answer.join(',') : String(answer);
    } else {
      answer = typeof answer === 'string' ? answer.trim() : String(answer ?? '');
    }

    // EJE E14-FIX: extraer questionId desde key "q_{id}" si el schema viene del wizard.
    // Regex anclado /^q_(\d+)$/ — evita falsos positivos en keys legacy ("q_general", "questionnaire").
    let questionId = questionIdMap[key] ?? null;
    if (questionId == null) {
      const match = /^q_(\d+)$/.exec(key);
      if (match) {
        const parsed = Number(match[1]);
        // FIX-INT2 (E-02 2026-05-22): defense-in-depth contra IDs fuera de rango Number.MAX_SAFE_INTEGER.
        // Sin este check, un atacante podría inyectar `q_999999999999999999` (18 dígitos) y el Number()
        // lo trunca silenciosamente a un valor cercano pero distinto, generando questionId distorsionado
        // que el backend acepta como "long" y puede colisionar con IDs reales. Number.isSafeInteger
        // garantiza que el ID parseado entra en el rango representable de JS sin pérdida.
        questionId = Number.isSafeInteger(parsed) ? parsed : null;
      }
    }

    return {
      questionId,
      answer,
    };
  });
};

// ── Individual field renderers ────────────────────────────────────────────────

const FieldError = ({ id, error }) =>
  error ? (
    <p id={id} className="bfs-field-error" role="alert" aria-live="polite">
      {error}
    </p>
  ) : null;

const FieldLabel = ({ htmlFor, title, required }) => (
  <label htmlFor={htmlFor} className="bfs-field-label">
    {title}
    {required && <span className="bfs-required-mark" aria-hidden="true"> *</span>}
  </label>
);

const TextField = ({ field, value, onChange, error, inputId, errorId }) => (
  <div className={`bfs-field bfs-field--text${error ? ' bfs-field--error' : ''}`}>
    <FieldLabel htmlFor={inputId} title={field.title} required={field.required} />
    {field.description && <p className="bfs-field-desc">{field.description}</p>}
    <input
      id={inputId}
      type="text"
      className="bfs-input"
      value={value ?? ''}
      onChange={(e) => onChange(field.key, e.target.value)}
      aria-required={field.required}
      aria-describedby={error ? errorId : undefined}
      maxLength={500}
      autoComplete="off"
    />
    <FieldError id={errorId} error={error} />
  </div>
);

const TextareaField = ({ field, value, onChange, error, inputId, errorId }) => (
  <div className={`bfs-field bfs-field--textarea${error ? ' bfs-field--error' : ''}`}>
    <FieldLabel htmlFor={inputId} title={field.title} required={field.required} />
    {field.description && <p className="bfs-field-desc">{field.description}</p>}
    <textarea
      id={inputId}
      className="bfs-textarea"
      value={value ?? ''}
      onChange={(e) => onChange(field.key, e.target.value)}
      aria-required={field.required}
      aria-describedby={error ? errorId : undefined}
      maxLength={1000}
      rows={4}
    />
    <FieldError id={errorId} error={error} />
  </div>
);

const RadioField = ({ field, value, onChange, error, inputId, errorId }) => (
  <div
    className={`bfs-field bfs-field--radio${error ? ' bfs-field--error' : ''}`}
    role="group"
    aria-labelledby={`${inputId}-legend`}
    aria-describedby={error ? errorId : undefined}
  >
    <span id={`${inputId}-legend`} className="bfs-field-label">
      {field.title}
      {field.required && <span className="bfs-required-mark" aria-hidden="true"> *</span>}
    </span>
    {field.description && <p className="bfs-field-desc">{field.description}</p>}
    <div className="bfs-radio-group">
      {field.options.map((opt) => {
        const radioId = `${inputId}-${opt.value}`;
        return (
          <label key={opt.value} htmlFor={radioId} className="bfs-radio-label">
            <input
              id={radioId}
              type="radio"
              name={inputId}
              value={opt.value}
              checked={value === opt.value}
              onChange={() => onChange(field.key, opt.value)}
              aria-required={field.required}
              className="bfs-radio-input"
            />
            <span className="bfs-radio-text">{opt.label}</span>
          </label>
        );
      })}
    </div>
    <FieldError id={errorId} error={error} />
  </div>
);

const SelectField = ({ field, value, onChange, error, inputId, errorId }) => (
  <div className={`bfs-field bfs-field--select${error ? ' bfs-field--error' : ''}`}>
    <FieldLabel htmlFor={inputId} title={field.title} required={field.required} />
    {field.description && <p className="bfs-field-desc">{field.description}</p>}
    <select
      id={inputId}
      className="bfs-select"
      value={value ?? ''}
      onChange={(e) => onChange(field.key, e.target.value)}
      aria-required={field.required}
      aria-describedby={error ? errorId : undefined}
    >
      <option value="">Seleccioná una opción...</option>
      {field.options.map((opt) => (
        <option key={opt.value} value={opt.value}>
          {opt.label}
        </option>
      ))}
    </select>
    <FieldError id={errorId} error={error} />
  </div>
);

const CheckboxField = ({ field, value, onChange, error, inputId, errorId }) => {
  // value is string[] for CHECKBOX
  const selected = Array.isArray(value) ? value : [];

  const handleToggle = (optValue) => {
    if (selected.includes(optValue)) {
      onChange(field.key, selected.filter((v) => v !== optValue));
    } else {
      onChange(field.key, [...selected, optValue]);
    }
  };

  return (
    <div
      className={`bfs-field bfs-field--checkbox${error ? ' bfs-field--error' : ''}`}
      role="group"
      aria-labelledby={`${inputId}-legend`}
      aria-describedby={error ? errorId : undefined}
    >
      <span id={`${inputId}-legend`} className="bfs-field-label">
        {field.title}
        {field.required && <span className="bfs-required-mark" aria-hidden="true"> *</span>}
      </span>
      {field.description && <p className="bfs-field-desc">{field.description}</p>}
      <div className="bfs-checkbox-group">
        {field.options.map((opt) => {
          const cbId = `${inputId}-${opt.value}`;
          return (
            <label key={opt.value} htmlFor={cbId} className="bfs-checkbox-label">
              <input
                id={cbId}
                type="checkbox"
                value={opt.value}
                checked={selected.includes(opt.value)}
                onChange={() => handleToggle(opt.value)}
                className="bfs-checkbox-input"
              />
              <span className="bfs-checkbox-text">{opt.label}</span>
            </label>
          );
        })}
      </div>
      <FieldError id={errorId} error={error} />
    </div>
  );
};

const BooleanField = ({ field, value, onChange, error, inputId, errorId }) => (
  <div
    className={`bfs-field bfs-field--boolean${error ? ' bfs-field--error' : ''}`}
    role="group"
    aria-labelledby={`${inputId}-legend`}
    aria-describedby={error ? errorId : undefined}
  >
    <span id={`${inputId}-legend`} className="bfs-field-label">
      {field.title}
      {field.required && <span className="bfs-required-mark" aria-hidden="true"> *</span>}
    </span>
    {field.description && <p className="bfs-field-desc">{field.description}</p>}
    <div className="bfs-radio-group">
      {[
        { value: 'true', label: 'Sí' },
        { value: 'false', label: 'No' },
      ].map((opt) => {
        const radioId = `${inputId}-${opt.value}`;
        return (
          <label key={opt.value} htmlFor={radioId} className="bfs-radio-label">
            <input
              id={radioId}
              type="radio"
              name={inputId}
              value={opt.value}
              checked={value === opt.value}
              onChange={() => onChange(field.key, opt.value)}
              aria-required={field.required}
              className="bfs-radio-input"
            />
            <span className="bfs-radio-text">{opt.label}</span>
          </label>
        );
      })}
    </div>
    <FieldError id={errorId} error={error} />
  </div>
);

const DateField = ({ field, value, onChange, error, inputId, errorId }) => (
  <div className={`bfs-field bfs-field--date${error ? ' bfs-field--error' : ''}`}>
    <FieldLabel htmlFor={inputId} title={field.title} required={field.required} />
    {field.description && <p className="bfs-field-desc">{field.description}</p>}
    <input
      id={inputId}
      type="date"
      className="bfs-input bfs-input--date"
      value={value ?? ''}
      onChange={(e) => onChange(field.key, e.target.value)}
      aria-required={field.required}
      aria-describedby={error ? errorId : undefined}
    />
    <FieldError id={errorId} error={error} />
  </div>
);

// ── Field dispatcher ──────────────────────────────────────────────────────────

const FormField = ({ field, value, onChange, error, baseId }) => {
  const inputId = `${baseId}-${field.key}`;
  const errorId = `${inputId}-error`;

  const props = { field, value, onChange, error, inputId, errorId };

  switch (field.uiType) {
    case 'TEXTAREA':   return <TextareaField {...props} />;
    case 'RADIO':      return <RadioField {...props} />;
    case 'SELECT':     return <SelectField {...props} />;
    case 'CHECKBOX':   return <CheckboxField {...props} />;
    case 'BOOLEAN':    return <BooleanField {...props} />;
    case 'DATE':       return <DateField {...props} />;
    default:           return <TextField {...props} />;
  }
};

// ── Main Component ────────────────────────────────────────────────────────────

/**
 * BookingFormStep — dynamic form renderer for the pre-booking flow.
 *
 * @param {Object} props
 * @param {string} props.companyUsername - Company @username (resolved from company object)
 * @param {Function} props.onComplete - Called with RoutingResultDTO when form is submitted successfully
 * @param {Function} props.onSkip - Called when no form is needed (null from API or 204)
 * @param {Function} [props.onError] - Called on unrecoverable error (optional — defaults to toast)
 */
const BookingFormStep = ({ companyUsername, onComplete, onSkip, onError }) => {
  const baseId = useId();

  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState(null);           // BookingFormResponseDTO | null
  const [fields, setFields] = useState([]);          // Parsed field descriptors
  const [values, setValues] = useState({});          // { fieldKey: value }
  const [errors, setErrors] = useState({});          // { fieldKey: errorMessage }

  // Fetch the active form on mount
  const fetchForm = useCallback(async () => {
    setLoading(true);
    try {
      const activeForm = await getActiveBookingForm(companyUsername);
      if (!activeForm) {
        // 204 or no active form — skip this step transparently
        onSkip();
        return;
      }
      const parsed = parseSchemaToFields(activeForm.schemaJson);
      if (parsed.length === 0) {
        // Schema is valid JSON but has no parseable questions — skip to avoid empty form
        logger.warn('[BookingFormStep] No parseable fields in schemaJson, skipping form step');
        onSkip();
        return;
      }
      setForm(activeForm);
      setFields(parsed);
    } catch (err) {
      // FIX-F-3 (CR-3 Marketing 2026-05-22): sentinel estructurado para monitoring/Sentry futuro.
      // Antes era logger.error genérico. Ahora incluye sentinel + contexto para que el owner
      // (Andy) pueda diagnosticar si Laura reporta "no me apareció el formulario".
      logger.error('[BookingFormStep] form-fetch-failed', {
        sentinel: 'LF8_FETCH_FORM_FAILED',
        companyUsername,
        errorMessage: err?.message,
        errorStatus: err?.status ?? err?.response?.status ?? null,
      });
      showToast('Error al cargar el formulario. Continuando sin él.', 'error');
      // Non-critical: proceed to slot picker even if form fails
      if (onError) onError(err);
      else onSkip();
    } finally {
      setLoading(false);
    }
  }, [companyUsername, onSkip, onError]);

  useEffect(() => {
    if (companyUsername) fetchForm();
  }, [fetchForm, companyUsername]);

  const handleChange = useCallback((key, value) => {
    setValues((prev) => ({ ...prev, [key]: value }));
    // Clear error on change (inline validation on blur is too late for a smooth UX in a wizard)
    setErrors((prev) => {
      if (!prev[key]) return prev; // Avoid re-render if already clean
      const next = { ...prev };
      delete next[key];
      return next;
    });
  }, []);

  const handleSubmit = async (e) => {
    e.preventDefault();

    // Client-side validation before hitting the network
    const validationErrors = validateFormAnswers(fields, values);
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors);
      // Scroll to first error field for accessibility
      const firstErrorKey = Object.keys(validationErrors)[0];
      const el = document.getElementById(`${baseId}-${firstErrorKey}`);
      if (el) el.focus();
      return;
    }

    setSubmitting(true);
    setErrors({});

    try {
      const answers = serializeAnswers(fields, values);
      const routingResult = await submitBookingForm(companyUsername, form.id, answers);
      onComplete(routingResult);
    } catch (err) {
      // FIX-F-3 (CR-3 Marketing 2026-05-22): sentinel + contexto estructurado.
      // El usuario VE el error (showToast + setErrors._submit ya estaba), pero antes el log
      // del backend NO incluía sentinel para monitoreo. Ahora con sentinel "LF8_SUBMIT_FAILED"
      // el owner puede grep el log si Laura reporta "llené el form y no pasó nada".
      logger.error('[BookingFormStep] form-submit-failed', {
        sentinel: 'LF8_SUBMIT_FAILED',
        companyUsername,
        formId: form?.id,
        fieldCount: fields.length,
        errorMessage: err?.message,
        errorStatus: err?.status ?? err?.response?.status ?? null,
      });
      const msg = err?.message || 'Error al enviar el formulario. Intentá nuevamente.';
      showToast(msg, 'error');
      setErrors({ _submit: msg });
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return (
      <div className="bfs-loading">
        <LoadingSpinnerBlock minHeight="200px" />
      </div>
    );
  }

  // Defensive: if fields are empty after load (should have called onSkip — but belt+suspenders)
  if (!form || fields.length === 0) return null;

  return (
    <div className="bfs-container">
      <div className="bfs-header">
        <h3 className="bfs-title">Antes de reservar</h3>
        <p className="bfs-subtitle">
          Por favor completá el siguiente formulario para que podamos ayudarte mejor.
        </p>
      </div>

      <form className="bfs-form" onSubmit={handleSubmit} noValidate>
        <div className="bfs-fields">
          {fields.map((field) => (
            <FormField
              key={field.key}
              field={field}
              value={values[field.key]}
              onChange={handleChange}
              error={errors[field.key]}
              baseId={baseId}
            />
          ))}
        </div>

        {/* Global submit error (network / unexpected) */}
        {errors._submit && (
          <p className="bfs-submit-error" role="alert">
            {errors._submit}
          </p>
        )}

        <div className="bfs-actions">
          <button
            type="submit"
            className="bfs-btn-submit"
            disabled={submitting}
            aria-busy={submitting}
          >
            {submitting ? 'Enviando...' : 'Continuar'}
          </button>
        </div>
      </form>
    </div>
  );
};

export default BookingFormStep;
