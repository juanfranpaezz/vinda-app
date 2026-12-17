/**
 * QuestionForm — modal para crear o editar UNA pregunta del wizard.
 *
 * Diseño UX (psicología Laura):
 * 1. Modal aislado: edición de pregunta es contexto separado del resto del wizard.
 *    Justificación: Laura tiene 2-3 preguntas; un modal aísla foco y reduce cognitive load.
 * 2. Tipos en lenguaje no técnico ("Lista de opciones" no "SINGLE_CHOICE"; "Sí o No" no "BOOLEAN").
 * 3. Opciones inline editables si tipo es SINGLE_CHOICE o MULTI_CHOICE.
 *    Cuando se crea pregunta nueva: opciones quedan en estado local hasta submit.
 *    Cuando se edita: opciones se gestionan via OptionEditor independiente fuera de este modal
 *    (se invoca después de guardar pregunta).
 * 4. Validación inline: textos obligatorios + al menos 1 opción si tipo lo requiere.
 *
 * EJE 17 — Flujo Laura V1.0 (2026-05-22).
 *
 * Props:
 *   isOpen       boolean
 *   initialData  null | FormQuestionDTO.Response (null = crear, objeto = editar)
 *   onSave       (data) => Promise<void>  payload: CreateRequest shape
 *   onCancel     () => void
 */
import React, { useState, useEffect } from 'react';
import Modal from '../../ui/Modal';
import Button from '../../ui/Button';

// [UX-LOCK] Tipos de pregunta en lenguaje criollo Laura (NO "Single Choice / Boolean / Text").
// Cualquier cambio acá requiere CEO approval — afecta percepción no-tech del wizard.
const QUESTION_TYPE_LABELS = {
  SINGLE_CHOICE: 'Lista de opciones (una sola respuesta)',
  MULTI_CHOICE: 'Lista de opciones (varias respuestas)',
  TEXT: 'Texto libre',
  BOOLEAN: 'Sí o No',
};

// Tipos que requieren opciones — control de UI inline
const TYPES_WITH_OPTIONS = new Set(['SINGLE_CHOICE', 'MULTI_CHOICE']);

// Generador de optionValue desde optionText.
// Slug simple: lowercase + reemplaza espacios por _ + remueve no-alfanumérico.
// Se ofrece pre-llenado al crear opción nueva — el owner puede sobreescribir.
const slugify = (text) => {
  if (!text) return '';
  return text
    .toLowerCase()
    .normalize('NFD').replace(/[̀-ͯ]/g, '') // remove diacritics
    .replace(/[^a-z0-9\s_-]/g, '')
    .trim()
    .replace(/\s+/g, '_')
    .substring(0, 100); // backend max length
};

const QuestionForm = ({ isOpen, initialData, onSave, onCancel }) => {
  const isEditing = !!initialData;

  const [questionText, setQuestionText] = useState('');
  const [questionType, setQuestionType] = useState('SINGLE_CHOICE');
  const [isRequired, setIsRequired] = useState(true);
  const [displayOrder, setDisplayOrder] = useState(1);
  // Opciones inline solo en CREATE mode (en edit van por OptionEditor separado)
  const [inlineOptions, setInlineOptions] = useState([{ optionText: '', optionValue: '' }]);
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState([]);

  // Reset on modal open
  useEffect(() => {
    if (isOpen) {
      if (initialData) {
        setQuestionText(initialData.questionText || '');
        setQuestionType(initialData.questionType || 'SINGLE_CHOICE');
        setIsRequired(initialData.isRequired !== false);
        setDisplayOrder(initialData.displayOrder || 1);
        setInlineOptions([{ optionText: '', optionValue: '' }]); // not used in edit
      } else {
        setQuestionText('');
        setQuestionType('SINGLE_CHOICE');
        setIsRequired(true);
        setDisplayOrder(1);
        setInlineOptions([{ optionText: '', optionValue: '' }]);
      }
      setErrors([]);
    }
  }, [isOpen, initialData]);

  const handleAddInlineOption = () => {
    setInlineOptions((prev) => [...prev, { optionText: '', optionValue: '' }]);
  };

  const handleRemoveInlineOption = (index) => {
    setInlineOptions((prev) => prev.filter((_, i) => i !== index));
  };

  const handleInlineOptionTextChange = (index, value) => {
    setInlineOptions((prev) => prev.map((opt, i) => {
      if (i !== index) return opt;
      // Auto-fill optionValue si está vacío (UX: ahorra al owner escribir el slug)
      // Si el owner ya editó manualmente optionValue, NO lo sobreescribimos.
      const autoFilled = !opt.optionValue || opt.optionValue === slugify(opt.optionText);
      return {
        optionText: value,
        optionValue: autoFilled ? slugify(value) : opt.optionValue,
      };
    }));
  };

  const handleInlineOptionValueChange = (index, value) => {
    setInlineOptions((prev) => prev.map((opt, i) =>
      i === index ? { ...opt, optionValue: value } : opt
    ));
  };

  const validate = () => {
    const errs = [];
    if (!questionText.trim()) errs.push('El texto de la pregunta es obligatorio');
    if (questionText.length > 500) errs.push('El texto no puede superar 500 caracteres');

    if (!isEditing && TYPES_WITH_OPTIONS.has(questionType)) {
      const validOptions = inlineOptions.filter((o) => o.optionText.trim() && o.optionValue.trim());
      if (validOptions.length < 1) {
        errs.push('Agregá al menos una opción');
      }
      // Validar slugs únicos
      const slugs = validOptions.map((o) => o.optionValue.trim());
      if (new Set(slugs).size !== slugs.length) {
        errs.push('Los identificadores internos de las opciones deben ser únicos');
      }
    }
    return errs;
  };

  const handleSubmit = async () => {
    const errs = validate();
    if (errs.length > 0) {
      setErrors(errs);
      return;
    }

    setSaving(true);
    try {
      // Payload shape per backend FormQuestionDTO.CreateRequest
      const payload = {
        questionText: questionText.trim(),
        questionType,
        displayOrder,
        isRequired,
      };

      // Solo enviar opciones en CREATE mode + tipo con opciones
      if (!isEditing && TYPES_WITH_OPTIONS.has(questionType)) {
        const validOptions = inlineOptions
          .filter((o) => o.optionText.trim() && o.optionValue.trim())
          .map((o, idx) => ({
            optionText: o.optionText.trim(),
            optionValue: o.optionValue.trim(),
            displayOrder: idx + 1,
          }));
        payload.options = validOptions;
      }

      await onSave(payload);
      // Modal cerrará desde el parent al recibir onSave resuelto
    } catch (err) {
      // El parent maneja toast de error; acá solo dejamos de "guardando"
      // pero si onSave throw, lo capturamos para no quedar congelados
      setErrors([err?.message || 'Error al guardar la pregunta']);
    } finally {
      setSaving(false);
    }
  };

  const fieldStyle = { marginBottom: '1.25rem' };
  const labelStyle = {
    display: 'block',
    fontSize: 'var(--text-xs)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-text-secondary)',
    marginBottom: '0.5rem',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
  };
  const inputStyle = {
    width: '100%',
    padding: '0.75rem 1rem',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    fontSize: 'var(--text-base)',
    fontFamily: 'inherit',
    backgroundColor: 'var(--color-surface)',
    color: 'var(--color-text)',
    boxSizing: 'border-box',
    minHeight: 'var(--min-touch-target)',
  };
  const selectStyle = { ...inputStyle, cursor: 'pointer' };
  const hintStyle = {
    fontSize: 'var(--text-xs)',
    color: 'var(--color-text-tertiary)',
    marginTop: '0.25rem',
    lineHeight: '1.4',
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onCancel}
      title={isEditing ? 'Editar pregunta' : 'Nueva pregunta'}
      footer={
        <>
          <Button onClick={onCancel} variant="secondary" disabled={saving}>
            Cancelar
          </Button>
          <Button onClick={handleSubmit} variant="primary" disabled={saving}>
            {saving ? 'Guardando…' : (isEditing ? 'Guardar cambios' : 'Crear pregunta')}
          </Button>
        </>
      }
    >
      {/* Texto de la pregunta */}
      <div style={fieldStyle}>
        <label htmlFor="qf-text" style={labelStyle}>
          Texto de la pregunta *
        </label>
        <input
          id="qf-text"
          type="text"
          value={questionText}
          onChange={(e) => { setQuestionText(e.target.value); setErrors([]); }}
          placeholder="Ej: ¿Es tu primera consulta?"
          maxLength={500}
          style={inputStyle}
        />
        <p style={hintStyle}>
          Lo que va a leer tu clienta. Máximo 500 caracteres.
        </p>
      </div>

      {/* Tipo de pregunta */}
      <div style={fieldStyle}>
        <label htmlFor="qf-type" style={labelStyle}>
          Tipo de respuesta *
        </label>
        <select
          id="qf-type"
          value={questionType}
          onChange={(e) => { setQuestionType(e.target.value); setErrors([]); }}
          disabled={isEditing}  /* No cambiar tipo de pregunta ya creada — invalidaría opciones */
          style={selectStyle}
        >
          {Object.entries(QUESTION_TYPE_LABELS).map(([value, label]) => (
            <option key={value} value={value}>{label}</option>
          ))}
        </select>
        <p style={hintStyle}>
          {isEditing
            ? 'No se puede cambiar el tipo de una pregunta ya creada. Eliminala y creá una nueva si querés cambiar el tipo.'
            : 'Elegí cómo va a responder tu clienta.'}
        </p>
      </div>

      {/* Obligatoria */}
      <div style={fieldStyle}>
        <label style={{
          display: 'flex',
          alignItems: 'center',
          gap: '0.5rem',
          cursor: 'pointer',
          color: 'var(--color-text)',
        }}>
          <input
            type="checkbox"
            checked={isRequired}
            onChange={(e) => setIsRequired(e.target.checked)}
            style={{
              width: '18px',
              height: '18px',
              cursor: 'pointer',
              accentColor: 'var(--color-primary)',
            }}
          />
          <span>Es obligatoria para reservar</span>
        </label>
        <p style={hintStyle}>
          Si está marcada, la clienta no puede seguir sin responderla.
        </p>
      </div>

      {/* Opciones inline (solo CREATE + tipo con opciones) */}
      {!isEditing && TYPES_WITH_OPTIONS.has(questionType) && (
        <div style={fieldStyle}>
          <label style={labelStyle}>
            Opciones de respuesta *
          </label>
          <p style={hintStyle}>
            Las opciones que tu clienta va a poder elegir. Podés agregar, sacar o cambiar opciones
            después de crear la pregunta.
          </p>
          <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem', marginTop: '0.75rem' }}>
            {inlineOptions.map((opt, idx) => (
              <div
                key={idx}
                style={{
                  display: 'flex',
                  gap: '0.5rem',
                  alignItems: 'flex-start',
                  padding: '0.75rem',
                  background: 'var(--color-surface-raised)',
                  border: '1px solid var(--color-border)',
                  borderRadius: 'var(--radius-sm)',
                }}
              >
                <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
                  <input
                    type="text"
                    value={opt.optionText}
                    onChange={(e) => handleInlineOptionTextChange(idx, e.target.value)}
                    placeholder="Ej: Primera vez"
                    maxLength={255}
                    style={{ ...inputStyle, fontSize: 'var(--text-sm)' }}
                  />
                  <input
                    type="text"
                    value={opt.optionValue}
                    onChange={(e) => handleInlineOptionValueChange(idx, e.target.value)}
                    placeholder="ID interno (se autocompleta)"
                    maxLength={100}
                    style={{
                      ...inputStyle,
                      fontSize: 'var(--text-xs)',
                      fontFamily: 'Menlo, Consolas, monospace',
                      backgroundColor: 'var(--color-bg)',
                    }}
                  />
                </div>
                {inlineOptions.length > 1 && (
                  <button
                    type="button"
                    onClick={() => handleRemoveInlineOption(idx)}
                    aria-label={`Eliminar opción ${idx + 1}`}
                    style={{
                      background: 'transparent',
                      border: '1px solid var(--color-border)',
                      borderRadius: 'var(--radius-sm)',
                      color: 'var(--color-text-secondary)',
                      cursor: 'pointer',
                      padding: '0.5rem 0.75rem',
                      fontSize: 'var(--text-lg)',
                      lineHeight: 1,
                      minWidth: '44px',
                      minHeight: '44px',
                    }}
                  >
                    ×
                  </button>
                )}
              </div>
            ))}
          </div>
          <button
            type="button"
            onClick={handleAddInlineOption}
            style={{
              marginTop: '0.75rem',
              background: 'transparent',
              border: '1px dashed var(--color-border-strong)',
              borderRadius: 'var(--radius-sm)',
              color: 'var(--color-text)',
              cursor: 'pointer',
              padding: '0.625rem 1rem',
              fontSize: 'var(--text-sm)',
              width: '100%',
              minHeight: 'var(--min-touch-target)',
            }}
          >
            + Agregar otra opción
          </button>
        </div>
      )}

      {/* Errores de validación */}
      {errors.length > 0 && (
        <div
          role="alert"
          style={{
            marginTop: '1rem',
            padding: '0.75rem 1rem',
            background: 'var(--color-error-bg)',
            border: '1px solid var(--color-error-border)',
            borderRadius: 'var(--radius-sm)',
          }}
        >
          <ul style={{ margin: 0, paddingLeft: '1.25rem', color: 'var(--color-error)' }}>
            {errors.map((err, i) => (
              <li key={i} style={{ fontSize: 'var(--text-sm)', lineHeight: 1.4 }}>{err}</li>
            ))}
          </ul>
        </div>
      )}
    </Modal>
  );
};

export default QuestionForm;
