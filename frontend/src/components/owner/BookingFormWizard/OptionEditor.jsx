/**
 * OptionEditor — gestor de opciones de UNA pregunta ya guardada.
 *
 * Diseño UX:
 * 1. Inline (no modal): se expande debajo de la pregunta en QuestionList.
 * 2. Cada opción es una fila con: optionText + optionValue + botón eliminar.
 * 3. Botón "+ Agregar opción" al final de la lista.
 * 4. Edit-in-place (no modal por opción) — feedback inmediato + Save explícito por opción.
 * 5. Si la pregunta NO es SINGLE_CHOICE / MULTI_CHOICE, no se renderiza (TEXT/BOOLEAN no tienen opciones).
 *
 * EJE 17 — Flujo Laura V1.0 (2026-05-22).
 *
 * Props:
 *   formId         number
 *   question       FormQuestionDTO.Response (con question.options)
 *   onAddOption    (questionId, payload) => Promise<FormOptionDTO.Response>
 *   onUpdateOption (questionId, optionId, payload) => Promise<FormOptionDTO.Response>
 *   onDeleteOption (questionId, optionId) => Promise<void>
 *   onAfterChange  () => void  — invocado tras cualquier mutación (para refresh parent state)
 */
import React, { useState } from 'react';

// Mismos tipos que QuestionForm.jsx — duplicación deliberada para evitar dependency entre
// componentes que pueden migrar a archivos separados en el futuro.
// R-46: tipos hardcoded acá porque solo aplica a SINGLE/MULTI_CHOICE — TEXT/BOOLEAN bypaseamos render.
const TYPES_WITH_OPTIONS = new Set(['SINGLE_CHOICE', 'MULTI_CHOICE']);

const slugify = (text) => {
  if (!text) return '';
  return text
    .toLowerCase()
    .normalize('NFD').replace(/[̀-ͯ]/g, '')
    .replace(/[^a-z0-9\s_-]/g, '')
    .trim()
    .replace(/\s+/g, '_')
    .substring(0, 100);
};

const OptionEditor = ({ question, onAddOption, onUpdateOption, onDeleteOption, onAfterChange }) => {
  // Si la pregunta no soporta opciones, no renderizar nada.
  // R-46: TEXT y BOOLEAN no admiten opciones por design del backend.
  if (!question || !TYPES_WITH_OPTIONS.has(question.questionType)) {
    return null;
  }

  const options = question.options || [];

  // Estado para nueva opción (al final de la lista)
  const [newOptionText, setNewOptionText] = useState('');
  const [newOptionValue, setNewOptionValue] = useState('');
  const [savingNew, setSavingNew] = useState(false);

  // Estado para edición inline de opciones existentes:
  // { optionId: { optionText, optionValue, saving, dirty } }
  const [editingState, setEditingState] = useState({});

  const handleNewTextChange = (value) => {
    setNewOptionText(value);
    // Auto-fill value si el owner no lo editó manualmente
    if (!newOptionValue || newOptionValue === slugify(newOptionText)) {
      setNewOptionValue(slugify(value));
    }
  };

  const handleAddOption = async () => {
    if (!newOptionText.trim() || !newOptionValue.trim()) return;
    setSavingNew(true);
    try {
      await onAddOption(question.id, {
        optionText: newOptionText.trim(),
        optionValue: newOptionValue.trim(),
        displayOrder: (options.length || 0) + 1,
      });
      setNewOptionText('');
      setNewOptionValue('');
      onAfterChange?.();
    } finally {
      setSavingNew(false);
    }
  };

  const handleExistingChange = (optionId, field, value, currentOpt) => {
    setEditingState((prev) => {
      const existing = prev[optionId] || {
        optionText: currentOpt.optionText,
        optionValue: currentOpt.optionValue,
        saving: false,
        dirty: false,
      };
      const updated = { ...existing, [field]: value, dirty: true };
      // Auto-fill value si el owner edita text y no editó value manualmente
      if (field === 'optionText' && (!existing.dirty || existing.optionValue === slugify(existing.optionText))) {
        updated.optionValue = slugify(value);
      }
      return { ...prev, [optionId]: updated };
    });
  };

  const handleSaveExisting = async (optionId) => {
    const state = editingState[optionId];
    if (!state || !state.dirty) return;
    if (!state.optionText.trim() || !state.optionValue.trim()) return;

    setEditingState((prev) => ({
      ...prev,
      [optionId]: { ...prev[optionId], saving: true },
    }));

    try {
      await onUpdateOption(question.id, optionId, {
        optionText: state.optionText.trim(),
        optionValue: state.optionValue.trim(),
        // displayOrder preservamos del backend — no lo cambiamos en edit inline
        displayOrder: options.find((o) => o.id === optionId)?.displayOrder || 1,
      });
      setEditingState((prev) => {
        const next = { ...prev };
        delete next[optionId];
        return next;
      });
      onAfterChange?.();
    } catch (err) {
      setEditingState((prev) => ({
        ...prev,
        [optionId]: { ...prev[optionId], saving: false },
      }));
    }
  };

  const handleDelete = async (optionId) => {
    await onDeleteOption(question.id, optionId);
    onAfterChange?.();
  };

  // Estilos compartidos
  const inputStyle = {
    padding: '0.5rem 0.625rem',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    fontSize: 'var(--text-sm)',
    fontFamily: 'inherit',
    backgroundColor: 'var(--color-surface)',
    color: 'var(--color-text)',
    minHeight: '36px',
    boxSizing: 'border-box',
  };

  const slugInputStyle = {
    ...inputStyle,
    fontFamily: 'Menlo, Consolas, monospace',
    fontSize: 'var(--text-xs)',
    backgroundColor: 'var(--color-bg)',
    color: 'var(--color-text-secondary)',
  };

  return (
    <div
      style={{
        marginTop: '0.75rem',
        padding: '1rem',
        background: 'var(--color-surface-raised)',
        border: '1px solid var(--color-border)',
        borderRadius: 'var(--radius-sm)',
      }}
    >
      <div
        style={{
          fontSize: 'var(--text-xs)',
          fontWeight: 'var(--font-medium)',
          color: 'var(--color-text-secondary)',
          textTransform: 'uppercase',
          letterSpacing: '0.5px',
          marginBottom: '0.75rem',
        }}
      >
        Opciones ({options.length})
      </div>

      {options.length === 0 && (
        <p
          style={{
            fontSize: 'var(--text-sm)',
            color: 'var(--color-text-tertiary)',
            fontStyle: 'italic',
            margin: '0 0 0.75rem 0',
          }}
        >
          Todavía no hay opciones. Agregá la primera abajo.
        </p>
      )}

      {/* Lista de opciones existentes */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
        {options.map((opt) => {
          const editing = editingState[opt.id];
          const currentText = editing ? editing.optionText : opt.optionText;
          const currentValue = editing ? editing.optionValue : opt.optionValue;
          const isSaving = editing?.saving;
          const isDirty = editing?.dirty;

          return (
            <div
              key={opt.id}
              style={{
                display: 'flex',
                gap: '0.5rem',
                alignItems: 'center',
                padding: '0.5rem',
                background: 'var(--color-surface)',
                borderRadius: 'var(--radius-sm)',
                border: '1px solid var(--color-border)',
              }}
            >
              <div style={{ flex: 2 }}>
                <input
                  type="text"
                  value={currentText}
                  onChange={(e) => handleExistingChange(opt.id, 'optionText', e.target.value, opt)}
                  maxLength={255}
                  aria-label={`Texto de la opción ${opt.displayOrder}`}
                  style={{ ...inputStyle, width: '100%' }}
                />
              </div>
              <div style={{ flex: 1 }}>
                <input
                  type="text"
                  value={currentValue}
                  onChange={(e) => handleExistingChange(opt.id, 'optionValue', e.target.value, opt)}
                  maxLength={100}
                  aria-label={`ID interno de la opción ${opt.displayOrder}`}
                  style={{ ...slugInputStyle, width: '100%' }}
                />
              </div>

              {isDirty && (
                <button
                  type="button"
                  onClick={() => handleSaveExisting(opt.id)}
                  disabled={isSaving}
                  style={{
                    background: 'var(--color-primary)',
                    color: 'var(--color-text-inverse)',
                    border: 'none',
                    borderRadius: 'var(--radius-sm)',
                    padding: '0.5rem 0.75rem',
                    fontSize: 'var(--text-xs)',
                    cursor: isSaving ? 'not-allowed' : 'pointer',
                    fontWeight: 600,
                    textTransform: 'uppercase',
                    letterSpacing: '0.5px',
                    minHeight: '36px',
                    opacity: isSaving ? 0.6 : 1,
                  }}
                >
                  {isSaving ? 'Guardando…' : 'Guardar'}
                </button>
              )}

              <button
                type="button"
                onClick={() => handleDelete(opt.id)}
                aria-label={`Eliminar opción ${opt.optionText}`}
                title="Eliminar opción"
                style={{
                  background: 'transparent',
                  border: '1px solid var(--color-border)',
                  borderRadius: 'var(--radius-sm)',
                  color: 'var(--color-text-secondary)',
                  cursor: 'pointer',
                  padding: '0.25rem 0.625rem',
                  fontSize: 'var(--text-lg)',
                  lineHeight: 1,
                  minWidth: '36px',
                  minHeight: '36px',
                }}
              >
                ×
              </button>
            </div>
          );
        })}
      </div>

      {/* Form para agregar opción nueva */}
      <div
        style={{
          marginTop: '0.75rem',
          padding: '0.625rem',
          background: 'var(--color-bg-elevated)',
          border: '1px dashed var(--color-border-strong)',
          borderRadius: 'var(--radius-sm)',
          display: 'flex',
          gap: '0.5rem',
          alignItems: 'center',
        }}
      >
        <div style={{ flex: 2 }}>
          <input
            type="text"
            value={newOptionText}
            onChange={(e) => handleNewTextChange(e.target.value)}
            placeholder="Nueva opción (ej: Seguimiento)"
            maxLength={255}
            style={{ ...inputStyle, width: '100%' }}
          />
        </div>
        <div style={{ flex: 1 }}>
          <input
            type="text"
            value={newOptionValue}
            onChange={(e) => setNewOptionValue(e.target.value)}
            placeholder="ID (auto)"
            maxLength={100}
            style={{ ...slugInputStyle, width: '100%' }}
          />
        </div>
        <button
          type="button"
          onClick={handleAddOption}
          disabled={!newOptionText.trim() || !newOptionValue.trim() || savingNew}
          style={{
            background: 'var(--color-accent)',
            // [UX-LOCK] White literal sobre accent — replica del patrón Button.jsx:63 variant="accent".
            // Accent (teal) requiere contraste blanco fijo en ambos themes (no es text-inverse del bg).
            color: '#ffffff',
            border: 'none',
            borderRadius: 'var(--radius-sm)',
            padding: '0.5rem 0.875rem',
            fontSize: 'var(--text-xs)',
            cursor: (!newOptionText.trim() || !newOptionValue.trim() || savingNew) ? 'not-allowed' : 'pointer',
            fontWeight: 600,
            textTransform: 'uppercase',
            letterSpacing: '0.5px',
            minHeight: '36px',
            opacity: (!newOptionText.trim() || !newOptionValue.trim() || savingNew) ? 0.5 : 1,
          }}
        >
          {savingNew ? 'Agregando…' : '+ Agregar'}
        </button>
      </div>
    </div>
  );
};

export default OptionEditor;
