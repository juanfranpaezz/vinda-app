import React from 'react';
import './roomSchedule.css';

/**
 * BatchAssignWarningModal — prompt batch para asignar 1 servicio a N profesionales.
 *
 * Hermano de ServiceWarningModal.jsx (que cubre los modos SINGLE + BATCH-DYNAMIC).
 * Este componente cubre el modo BATCH-CLASSIC (modo clásico, multi-prof + 1 servicio):
 * un solo modal lista a TODOS los profesionales que no tienen el servicio único
 * seleccionado, con un CTA "Asignar a todos y continuar" que dispara las N
 * asignaciones en batch.
 *
 * Decisión CEO 2026-05-28:
 *  Q1=Reemplazar (el prompt reemplaza al banner sticky Q3=B viejo).
 *  Q2=Batch (un solo modal lista a todos; no secuencial uno-por-uno).
 *  Q3=Esperar re-click (tras confirmar, owner clickea "Guardar" otra vez manual).
 *
 * Reutiliza los estilos `swm-*` de roomSchedule.css (mismas clases que el
 * ServiceWarningModal) — visual identico, solo cambia el contenido textual.
 *
 * [UX-LOCK] Copy "Profesionales sin capacitación" + "Asignar y continuar" — preserva
 * el lenguaje del prompt original. CEO orden 2026-05-28. SENTINEL_SD5_BATCH_CLASSIC_2026_05_28
 */
const BatchAssignWarningModal = ({
  show,
  pendingProfessionals, // array de { id, name }
  selectedService,      // { id, name }
  onCancel,
  onConfirm,
}) => {
  // R-46: defensa contra props vacios/parciales — no render que mostrar copy roto.
  if (!show || !selectedService || !Array.isArray(pendingProfessionals) || pendingProfessionals.length === 0) {
    return null;
  }

  const profNames = pendingProfessionals.map(p => p.name).filter(Boolean);
  if (profNames.length === 0) return null;

  // R-46: singular vs plural — la lista puede tener 1 elemento (el caso 1-prof se
  // delega al modal SINGLE existente, pero como defensa por si llega 1 acá igual).
  const profWord = profNames.length === 1 ? 'El profesional' : 'Los profesionales';
  const profWordCap = profNames.length === 1 ? 'Asignar servicio' : 'Asignar a todos';
  const formattedProfs = profNames
    .map(n => `"${n}"`)
    .join(profNames.length === 2 ? ' y ' : ', ');

  return (
    <div className="swm-overlay">
      <div className="swm-card">
        <div className="swm-header">
          <span className="swm-header-icon"></span>
          <h3 className="swm-header-title">Profesionales sin capacitación</h3>
        </div>

        <div className="swm-body">
          <p>
            {profWord} <strong>{formattedProfs}</strong> no {profNames.length === 1 ? 'tiene' : 'tienen'} asignado el servicio{' '}
            <strong>"{selectedService.name}"</strong>.
          </p>
          <p>
            Para poder asignarlos a horarios de este servicio, primero deben tener la
            capacitación.
          </p>
          {/* R-46: en multi-prof, listar explicito a quienes vamos a asignar — el owner
              tiene que ver la lista para confiar antes de confirmar. Estilos inline para
              no requerir cambios en roomSchedule.css (mismo patrón que ServiceWarningModal
              uso para su lista de servicios). */}
          {profNames.length > 1 && (
            <ul
              style={{
                margin: '0.5rem 0 0.75rem 1.25rem',
                padding: 0,
                listStyle: 'disc',
                color: 'var(--color-text, #333)',
              }}
            >
              {profNames.map(name => (
                <li key={name} style={{ marginBottom: '0.25rem' }}>
                  {name}
                </li>
              ))}
            </ul>
          )}
          <p className="swm-info-box">
            <strong>Solución:</strong> Podemos asignarles el servicio automáticamente
            ahora mismo y luego continuar con los horarios.
          </p>
        </div>

        <div className="swm-actions">
          <button onClick={onCancel} className="swm-btn-cancel">
            Cancelar
          </button>
          <button onClick={onConfirm} className="swm-btn-confirm">
            {profWordCap} y continuar
          </button>
        </div>
      </div>
    </div>
  );
};

export default BatchAssignWarningModal;
