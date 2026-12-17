/**
 * QuestionList — lista de preguntas con expand/collapse + reorder + delete.
 *
 * Diseño UX:
 * 1. Card por pregunta con: número (#1, #2…) + texto + tipo (label criollo) + indicador "obligatoria".
 * 2. Acciones por pregunta: Subir / Bajar / Editar / Eliminar.
 * 3. Click en card → expand inline para mostrar OptionEditor (si la pregunta tiene opciones).
 * 4. NO drag-and-drop V1.0 (decisión PO — Laura tiene 2-3 preguntas; botones son más claros).
 * 5. Empty state si no hay preguntas — con CTA grande "Agregar primera pregunta".
 *
 * EJE 17 — Flujo Laura V1.0 (2026-05-22).
 *
 * Props:
 *   questions       FormQuestionDTO.Response[]
 *   onEdit          (question) => void
 *   onDelete        (question) => void
 *   onMoveUp        (question, index) => void  // null/disabled si index===0
 *   onMoveDown      (question, index) => void  // null/disabled si index===questions.length-1
 *   onAddOption     (questionId, payload) => Promise
 *   onUpdateOption  (questionId, optionId, payload) => Promise
 *   onDeleteOption  (questionId, optionId) => Promise
 *   onAfterChange   () => void  // refresh tras cualquier mutación de opciones
 *   onAddFirst      () => void  // CTA empty state
 */
import React, { useState } from 'react';
import Card from '../../ui/Card';
import Button from '../../ui/Button';
import OptionEditor from './OptionEditor';

/**
 * Empty state inline propio del wizard.
 * R-46: NO uso ui/EmptyState porque importa prop-types y no está disponible como dep en este build.
 * Diseño respeta tokens del design system + tono criollo Laura.
 */
const InlineEmptyState = ({ icon, title, description, ctaLabel, onCta }) => (
  <div style={{
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
    justifyContent: 'center',
    padding: '3rem 1.5rem',
    textAlign: 'center',
  }}>
    {icon && (
      <div style={{
        marginBottom: '1rem',
        color: 'var(--color-text-tertiary)',
        fontSize: '3rem',
        lineHeight: 1,
      }} aria-hidden="true">
        {icon}
      </div>
    )}
    <h3 style={{
      margin: 0,
      marginBottom: '0.5rem',
      fontSize: 'var(--text-lg)',
      fontWeight: 600,
      color: 'var(--color-text)',
      lineHeight: 1.3,
    }}>{title}</h3>
    {description && (
      <p style={{
        margin: 0,
        marginBottom: '1.5rem',
        fontSize: 'var(--text-sm)',
        color: 'var(--color-text-secondary)',
        lineHeight: 1.5,
        maxWidth: '420px',
      }}>{description}</p>
    )}
    {onCta && ctaLabel && (
      <Button variant="primary" onClick={onCta}>
        {ctaLabel}
      </Button>
    )}
  </div>
);

// Labels criollas para tipos (replica intencional con QuestionForm — desacopla render de form).
// R-46: si esto cambia, sincronizar con QuestionForm.QUESTION_TYPE_LABELS.
const QUESTION_TYPE_LABELS_SHORT = {
  SINGLE_CHOICE: 'Lista (una respuesta)',
  MULTI_CHOICE: 'Lista (varias respuestas)',
  TEXT: 'Texto libre',
  BOOLEAN: 'Sí o No',
};

const TYPES_WITH_OPTIONS = new Set(['SINGLE_CHOICE', 'MULTI_CHOICE']);

const QuestionList = ({
  questions = [],
  onEdit,
  onDelete,
  onMoveUp,
  onMoveDown,
  onAddOption,
  onUpdateOption,
  onDeleteOption,
  onAfterChange,
  onAddFirst,
}) => {
  // State local: qué preguntas están expandidas (mostrando OptionEditor).
  // Set para múltiples expanded simultáneamente sin re-collapse en cada toggle.
  const [expandedIds, setExpandedIds] = useState(new Set());

  const toggleExpanded = (questionId) => {
    setExpandedIds((prev) => {
      const next = new Set(prev);
      if (next.has(questionId)) {
        next.delete(questionId);
      } else {
        next.add(questionId);
      }
      return next;
    });
  };

  // Empty state — la lista vacía es UX-crítica (Laura abre por primera vez)
  if (questions.length === 0) {
    return (
      <InlineEmptyState
        icon="?"
        title="Todavía no agregaste preguntas"
        description="Las preguntas son lo que tu clienta va a responder antes de elegir turno. Sus respuestas filtran qué servicios y qué profesionales puede ver."
        ctaLabel={onAddFirst ? '+ Agregar primera pregunta' : undefined}
        onCta={onAddFirst}
      />
    );
  }

  const actionBtnStyle = {
    background: 'transparent',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    color: 'var(--color-text)',
    cursor: 'pointer',
    padding: '0.5rem 0.875rem',
    fontSize: 'var(--text-xs)',
    fontWeight: 500,
    letterSpacing: '0.25px',
    minHeight: '36px',
    transition: 'all var(--transition-fast)',
  };

  const dangerBtnStyle = {
    ...actionBtnStyle,
    borderColor: 'var(--color-error-border)',
    color: 'var(--color-error)',
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
      {questions.map((q, idx) => {
        const isExpanded = expandedIds.has(q.id);
        const hasOptions = TYPES_WITH_OPTIONS.has(q.questionType);
        const optionsCount = q.options?.length || 0;

        return (
          <Card key={q.id} style={{ padding: '1rem 1.25rem' }}>
            {/* Header: número + texto + meta */}
            <div
              style={{
                display: 'flex',
                gap: '0.75rem',
                alignItems: 'flex-start',
              }}
            >
              {/* Número de pregunta */}
              <div
                aria-label={`Pregunta número ${idx + 1}`}
                style={{
                  flexShrink: 0,
                  width: '28px',
                  height: '28px',
                  borderRadius: 'var(--radius-full)',
                  background: 'var(--color-primary)',
                  color: 'var(--color-text-inverse)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  fontSize: 'var(--text-xs)',
                  fontWeight: 700,
                }}
              >
                {idx + 1}
              </div>

              {/* Texto + tipo */}
              <div style={{ flex: 1, minWidth: 0 }}>
                <div
                  style={{
                    fontSize: 'var(--text-base)',
                    fontWeight: 600,
                    color: 'var(--color-text)',
                    lineHeight: 1.4,
                    marginBottom: '0.375rem',
                    wordBreak: 'break-word',
                  }}
                >
                  {q.questionText}
                </div>
                <div
                  style={{
                    display: 'flex',
                    flexWrap: 'wrap',
                    gap: '0.5rem',
                    alignItems: 'center',
                    fontSize: 'var(--text-xs)',
                    color: 'var(--color-text-secondary)',
                  }}
                >
                  <span
                    style={{
                      padding: '2px 8px',
                      background: 'var(--color-surface-raised)',
                      borderRadius: 'var(--radius-full)',
                      border: '1px solid var(--color-border)',
                    }}
                  >
                    {QUESTION_TYPE_LABELS_SHORT[q.questionType] || q.questionType}
                  </span>
                  {q.isRequired && (
                    <span style={{ color: 'var(--color-error)', fontWeight: 500 }}>
                      Obligatoria
                    </span>
                  )}
                  {hasOptions && (
                    <span>
                      {optionsCount} {optionsCount === 1 ? 'opción' : 'opciones'}
                    </span>
                  )}
                </div>
              </div>
            </div>

            {/* Acciones — wrap en mobile */}
            <div
              style={{
                marginTop: '0.875rem',
                display: 'flex',
                gap: '0.5rem',
                flexWrap: 'wrap',
                justifyContent: 'flex-end',
              }}
            >
              {/* Subir */}
              <button
                type="button"
                onClick={() => onMoveUp?.(q, idx)}
                disabled={idx === 0}
                aria-label="Subir pregunta"
                title="Subir"
                style={{
                  ...actionBtnStyle,
                  opacity: idx === 0 ? 0.4 : 1,
                  cursor: idx === 0 ? 'not-allowed' : 'pointer',
                }}
              >
                ↑
              </button>
              {/* Bajar */}
              <button
                type="button"
                onClick={() => onMoveDown?.(q, idx)}
                disabled={idx === questions.length - 1}
                aria-label="Bajar pregunta"
                title="Bajar"
                style={{
                  ...actionBtnStyle,
                  opacity: idx === questions.length - 1 ? 0.4 : 1,
                  cursor: idx === questions.length - 1 ? 'not-allowed' : 'pointer',
                }}
              >
                ↓
              </button>
              {/* Expand opciones (solo si aplica) */}
              {hasOptions && (
                <button
                  type="button"
                  onClick={() => toggleExpanded(q.id)}
                  aria-expanded={isExpanded}
                  style={actionBtnStyle}
                >
                  {isExpanded ? 'Ocultar opciones' : 'Ver opciones'}
                </button>
              )}
              {/* Editar */}
              <button
                type="button"
                onClick={() => onEdit?.(q)}
                style={actionBtnStyle}
              >
                Editar
              </button>
              {/* Eliminar */}
              <button
                type="button"
                onClick={() => onDelete?.(q)}
                style={dangerBtnStyle}
              >
                Eliminar
              </button>
            </div>

            {/* OptionEditor expandible */}
            {hasOptions && isExpanded && (
              <OptionEditor
                question={q}
                onAddOption={onAddOption}
                onUpdateOption={onUpdateOption}
                onDeleteOption={onDeleteOption}
                onAfterChange={onAfterChange}
              />
            )}
          </Card>
        );
      })}
    </div>
  );
};

export default QuestionList;
