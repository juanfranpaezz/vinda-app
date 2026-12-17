import React, { useState, useMemo } from 'react';
import AdvancedCalendar from '../calendar/AdvancedCalendar';
import './ProfessionalConflictModal.css';

/**
 * Modal para gestionar conflictos de horarios de profesionales.
 * Permite al usuario decidir qué hacer cuando un profesional tiene horarios
 * en otras salas que se superponen con los nuevos horarios a asignar.
 */
const ProfessionalConflictModal = ({
  isOpen,
  conflicts,          // Array de ProfessionalConflictDTO
  currentIndex,       // Índice del profesional actual
  decisions,          // Object: { professionalId: "reasignar" | "reasignar_y_eliminar_turnos" | "no_asignar" }
  roomName,           // Nombre de la sala actual
  onDecisionChange,   // (professionalId, decision) => void
  onNavigate,         // (newIndex) => void
  onCancel,          // () => void
  onApply            // () => void
}) => {
  if (!isOpen || !conflicts || conflicts.length === 0) return null;

  const currentProfessional = conflicts[currentIndex];
  const decision = decisions[currentProfessional.professionalId] || null;
  const hasMinimumWarning = currentProfessional.minimumProfessionalWarning !== null && 
                            currentProfessional.minimumProfessionalWarning !== undefined;

  // Calcular resumen por decisión
  const summary = useMemo(() => {
    const result = {
      willDelete: 0,
      willCreate: 0,
      willNotCreate: 0,
      willKeep: currentProfessional.blockingConflicts
    };

    // Si la decisión es "reasignar", calcular cuántos se crearán y cuántos no
    if (decision === 'reasignar' || decision === 'reasignar_y_eliminar_turnos') {
      result.willDelete = decision === 'reasignar' 
        ? currentProfessional.resolvableConflicts 
        : currentProfessional.totalConflicts;
        
      // Los que NO tienen conflicto con reservas se crearán
      result.willCreate = currentProfessional.proposedAppointments.filter(proposed => {
        // Verificar si este horario propuesto tiene conflicto bloqueante
        const hasBlockingConflict = currentProfessional.conflicts.some(conflict => 
          !conflict.resolvable &&
          conflict.date === proposed.date &&
          conflict.proposedStartTime === proposed.start &&
          conflict.proposedEndTime === proposed.end
        );
        return !hasBlockingConflict;
      }).length;

      // Los que tienen conflicto con reservas NO se crearán (solo para "reasignar")
      if (decision === 'reasignar') {
        result.willNotCreate = currentProfessional.proposedAppointments.length - result.willCreate;
      }
    }

    return result;
  }, [currentProfessional, decision]);

  // Preparar appointments para el calendario
  const calendarAppointments = useMemo(() => {
    const appointments = [];

    // Agregar horarios existentes con estilo similar a "agregar horarios"
    currentProfessional.existingAppointments.forEach(apt => {
      appointments.push({
        id: `existing-${apt.id}`,
        date: apt.date,
        start: apt.start,
        end: apt.end,
        title: apt.roomName,
        subtitle: apt.hasBookings ? 'CON RESERVAS' : 'Disponible',
        color: apt.hasBookings ? '#ef4444' : '#9ca3af',
        textColor: 'white',
        opacity: apt.hasBookings ? 0.95 : 0.5,
        className: apt.hasBookings ? 'appointment-booked' : 'appointment-available'
      });
    });

    // Agregar horarios propuestos
    currentProfessional.proposedAppointments.forEach((apt, idx) => {
      // Verificar si está bloqueado
      const isBlocked = currentProfessional.conflicts.some(conflict => 
        !conflict.resolvable &&
        conflict.date === apt.date &&
        conflict.proposedStartTime === apt.start &&
        conflict.proposedEndTime === apt.end
      );

      appointments.push({
        id: `proposed-${idx}`,
        date: apt.date,
        start: apt.start,
        end: apt.end,
        title: roomName,
        subtitle: isBlocked ? 'BLOQUEADO' : 'Nuevo',
        color: isBlocked ? '#fbbf24' : '#10b981',
        textColor: 'white',
        opacity: isBlocked ? 0.8 : 0.95,
        className: isBlocked ? 'appointment-blocked' : 'appointment-new'
      });
    });

    return appointments;
  }, [currentProfessional, roomName]);

  // Calcular si todos los profesionales tienen decisión
  const allResolved = Object.values(decisions).every(d => d && d !== null);

  const handlePrevious = () => {
    if (currentIndex > 0) {
      onNavigate(currentIndex - 1);
    }
  };

  const handleNext = () => {
    if (currentIndex < conflicts.length - 1) {
      onNavigate(currentIndex + 1);
    }
  };

  const getDecisionStatus = (profConflict) => {
    const dec = decisions[profConflict.professionalId];
    if (dec === 'reasignar' || dec === 'reasignar_y_eliminar_turnos' || dec === 'no_asignar') return '';
    return '?';
  };

  const getDecisionClass = (profConflict) => {
    const dec = decisions[profConflict.professionalId];
    if (dec === 'reasignar' || dec === 'reasignar_y_eliminar_turnos' || dec === 'no_asignar') return 'resolved';
    return 'pending';
  };

  return (
    <div className="professional-conflict-modal-overlay" onClick={(e) => {
      if (e.target === e.currentTarget) {
        // No cerrar automáticamente - usuario debe hacer clic en cancelar
      }
    }}>
      <div className="professional-conflict-modal">
        {/* HEADER */}
        <div className="prof-conflict-header">
          <div className="prof-conflict-title">
            <span className="prof-conflict-icon"></span>
            <h2>Conflictos de Horarios de Profesionales</h2>
          </div>
          <button className="prof-conflict-close" onClick={onCancel}></button>
        </div>

        {/* TABS DE PROFESIONALES */}
        <div className="prof-tabs-container">
          {conflicts.map((profConflict, idx) => (
            <button
              key={profConflict.professionalId}
              className={`prof-tab ${idx === currentIndex ? 'active' : ''} ${getDecisionClass(profConflict)}`}
              onClick={() => onNavigate(idx)}
            >
              <span className="prof-tab-name">{profConflict.professionalName}</span>
              <span className="prof-tab-status">{getDecisionStatus(profConflict)}</span>
            </button>
          ))}
        </div>

        {/* BODY */}
        <div className="prof-conflict-body">
          {/* INFO */}
          <div className="prof-conflict-info">
            <h3> {currentProfessional.professionalName}</h3>
            <p className="prof-conflict-summary">
               {currentProfessional.totalConflicts} conflicto{currentProfessional.totalConflicts !== 1 ? 's' : ''} detectado{currentProfessional.totalConflicts !== 1 ? 's' : ''}
              {currentProfessional.blockingConflicts > 0 && (
                <span className="blocking-count"> ({currentProfessional.blockingConflicts} bloqueado{currentProfessional.blockingConflicts !== 1 ? 's' : ''} con reservas)</span>
              )}
            </p>
          </div>

          {/* COLUMNA IZQUIERDA: DECISIÓN + CONFLICTOS */}
          <div className="prof-left-column">
            {/* DECISIÓN */}
            <div className="prof-decision-section">
              <h4> Decisión para este profesional:</h4>
              
              {/* Advertencia de profesional mínimo */}
              {hasMinimumWarning && (
                <div className="minimum-professional-warning">
                  <div className="warning-icon"></div>
                  <div className="warning-content">
                    <strong>Advertencia: Turnos quedarán sin profesionales</strong>
                    <p>
                      Este profesional es el único asignado a <strong>{currentProfessional.minimumProfessionalWarning.affectedAppointmentsCount} turno{currentProfessional.minimumProfessionalWarning.affectedAppointmentsCount !== 1 ? 's' : ''}</strong> que ya {currentProfessional.minimumProfessionalWarning.affectedAppointmentsCount !== 1 ? 'tienen' : 'tiene'} reservas.
                      Si lo reasignas, {currentProfessional.minimumProfessionalWarning.affectedAppointmentsCount !== 1 ? 'estos turnos quedarán' : 'este turno quedará'} sin profesionales.
                    </p>
                    <div className="affected-appointments-list">
                      {currentProfessional.minimumProfessionalWarning.affectedAppointments.map((apt, idx) => (
                        <div key={idx} className="affected-appointment-item">
                           {apt.date} • {apt.startTime} - {apt.endTime} • {apt.roomName} ({apt.bookingsCount} reserva{apt.bookingsCount !== 1 ? 's' : ''})
                        </div>
                      ))}
                    </div>
                  </div>
                </div>
              )}
              
              <div className="prof-decision-options">
                {/* Opción 1: Reasignar solo horarios disponibles */}
                {!hasMinimumWarning && (
                  <label className={`decision-option ${decision === 'reasignar' ? 'selected' : ''}`}>
                    <input
                      type="radio"
                      name={`decision-${currentProfessional.professionalId}`}
                      value="reasignar"
                      checked={decision === 'reasignar'}
                      onChange={() => onDecisionChange(currentProfessional.professionalId, 'reasignar')}
                    />
                    <div className="decision-content">
                      <strong>Reasignar horarios disponibles</strong>
                      {decision === 'reasignar' && (
                        <div className="decision-summary">
                           Se desasignará al profesional de {summary.willDelete} turno{summary.willDelete !== 1 ? 's' : ''} disponible{summary.willDelete !== 1 ? 's' : ''} en otras salas<br/>
                           Se asignará a {summary.willCreate} nuevo{summary.willCreate !== 1 ? 's' : ''} turno{summary.willCreate !== 1 ? 's' : ''} en esta sala<br/>
                          {summary.willNotCreate > 0 && (
                            <span className="warning-text">
                               NO se asignará a {summary.willNotCreate} turno{summary.willNotCreate !== 1 ? 's' : ''} (conflicto con reservas existentes)
                            </span>
                          )}
                        </div>
                      )}
                    </div>
                  </label>
                )}
                
                {/* Opción especial: Reasignar y eliminar turnos (solo si hay advertencia) */}
                {hasMinimumWarning && (
                  <label className={`decision-option ${decision === 'reasignar_y_eliminar_turnos' ? 'selected' : ''}`}>
                    <input
                      type="radio"
                      name={`decision-${currentProfessional.professionalId}`}
                      value="reasignar_y_eliminar_turnos"
                      checked={decision === 'reasignar_y_eliminar_turnos'}
                      onChange={() => onDecisionChange(currentProfessional.professionalId, 'reasignar_y_eliminar_turnos')}
                    />
                    <div className="decision-content">
                      <strong>Reasignar y eliminar los turnos afectados</strong>
                      {decision === 'reasignar_y_eliminar_turnos' && (
                        <div className="decision-summary">
                           Se eliminarán {summary.willDelete + currentProfessional.minimumProfessionalWarning.affectedAppointmentsCount} turno{(summary.willDelete + currentProfessional.minimumProfessionalWarning.affectedAppointmentsCount) !== 1 ? 's' : ''} completamente (incluyendo los que tienen reservas)<br/>
                           Se asignará al profesional en {summary.willCreate} nuevo{summary.willCreate !== 1 ? 's' : ''} turno{summary.willCreate !== 1 ? 's' : ''} de esta sala<br/>
                          {summary.willNotCreate > 0 && (
                            <span className="warning-text">
                               NO se asignará a {summary.willNotCreate} turno{summary.willNotCreate !== 1 ? 's' : ''} (conflicto con reservas)
                            </span>
                          )}
                          <span className="critical-warning">
                             LAS RESERVAS DE LOS TURNOS ELIMINADOS SE PERDERÁN
                          </span>
                        </div>
                      )}
                    </div>
                  </label>
                )}

                {/* Opción 2: No asignar */}
                <label className={`decision-option ${decision === 'no_asignar' ? 'selected' : ''}`}>
                  <input
                    type="radio"
                    name={`decision-${currentProfessional.professionalId}`}
                    value="no_asignar"
                    checked={decision === 'no_asignar'}
                    onChange={() => onDecisionChange(currentProfessional.professionalId, 'no_asignar')}
                  />
                  <div className="decision-content">
                    <strong>No asignar a esta sala</strong>
                    {decision === 'no_asignar' && (
                      <div className="decision-summary">
                        ℹ El profesional NO será asignado a esta sala. Sus horarios actuales en otras salas se mantendrán sin cambios.
                      </div>
                    )}
                  </div>
                </label>
              </div>
            </div>

            {/* LISTA DE CONFLICTOS */}
            <div className="prof-conflict-list">
              <h4> Conflictos detectados:</h4>
              <div className="conflict-items-scroll">
                {currentProfessional.conflicts.map((conflict, idx) => (
                  <div key={idx} className={`prof-conflict-item ${conflict.resolvable ? 'resolvable' : 'blocking'}`}>
                    <div className="conflict-item-header-row">
                      <span className="conflict-item-icon">{conflict.resolvable ? '' : ''}</span>
                      <span className="conflict-item-date">{conflict.date}</span>
                      <span className="conflict-item-badge">{conflict.resolvable ? 'Disponible' : 'CON RESERVAS'}</span>
                    </div>
                    <div className="conflict-item-details">
                      <div className="conflict-detail-row">
                        <strong>Actual:</strong> {conflict.conflictingRoomName} ({conflict.startTime} - {conflict.endTime})
                      </div>
                      <div className="conflict-detail-row">
                        <strong>Nuevo:</strong> {roomName} ({conflict.proposedStartTime} - {conflict.proposedEndTime})
                      </div>
                      <div className={`conflict-action ${conflict.resolvable ? 'will-delete' : 'will-keep'}`}>
                        → {conflict.resolvable ? 'Se eliminará si reasignas' : 'NO se puede eliminar (se mantendrá)'}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>

          {/* COLUMNA DERECHA: CALENDARIO */}
          <div className="prof-conflict-calendar">
            <div className="calendar-legend">
              <div className="legend-item">
                <div className="legend-color legend-color--available"></div>
                <span>Horarios existentes (disponibles)</span>
              </div>
              <div className="legend-item">
                <div className="legend-color legend-color--booked"></div>
                <span>Horarios con reservas (no eliminables)</span>
              </div>
              <div className="legend-item">
                <div className="legend-color legend-color--proposed"></div>
                <span>Nuevos horarios propuestos</span>
              </div>
              <div className="legend-item">
                <div className="legend-color legend-color--blocked"></div>
                <span>Bloqueado (conflicto con reservas)</span>
              </div>
            </div>
            
            <AdvancedCalendar
              appointments={calendarAppointments}
              schedule={[]}
              startHour={0}
              endHour={24}
              defaultView="week"
              containerHeight="600px"
              canCreate={false}
              canEdit={false}
              canDelete={false}
              showModal={false}
              showToolbar={true}
              slotDuration={60}
              storageKeyPrefix={`prof_conflict_${currentProfessional.professionalId}_`}
            />
          </div>
        </div>

        {/* FOOTER */}
        <div className="prof-conflict-footer">
          <div className="footer-navigation">
            <button
              className="btn-nav"
              onClick={handlePrevious}
              disabled={currentIndex === 0}
            >
              ← Anterior
            </button>
            <span className="nav-indicator">
              {currentIndex + 1} de {conflicts.length}
            </span>
            <button
              className="btn-nav"
              onClick={handleNext}
              disabled={currentIndex === conflicts.length - 1}
            >
              Siguiente →
            </button>
          </div>
          <div className="footer-actions">
            <button className="btn-cancel" onClick={onCancel}>
              Cancelar
            </button>
            <button 
              className="btn-apply" 
              onClick={onApply}
              disabled={!allResolved}
              title={!allResolved ? 'Tenés que tomar una decisión para todos los profesionales' : ''}
            >
              Aplicar Todo
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

export default ProfessionalConflictModal;

