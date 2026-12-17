import React from 'react';
import './roomSchedule.css';

/**
 * Modal shown when a professional doesn't have the selected service(s) assigned.
 * Offers to auto-assign the service(s) before adding/saving the schedule.
 *
 * UX-helper crítico para el owner — sin él, queda atascado sin entender por qué su
 * profesional no aparece habilitado para hacer los servicios del horario que está creando.
 *
 * Modos soportados (CEO 2026-05-28 — sobreescribe Q3=B 2026-05-26 que había votado banner-sólo):
 *
 *  A) SINGLE (clásico, legacy comportamiento original):
 *     - props: pendingProfessional + selectedService
 *     - 1 profesional x 1 servicio -> 1 asignación a confirmar.
 *
 *  B) MULTI-SERVICE (dinámico Q1=A): un único profesional, varios servicios faltantes:
 *     - props: pendingProfessional + pendingServices: [{id, name}]
 *     - 1 profesional x N servicios -> asignaciones en batch al confirmar.
 *
 * Si onConfirm devuelve una Promise (porque hace POSTs), el modal queda visible hasta
 * que resuelva — el caller debe llamar onCancel/onConfirm para cerrarlo.
 *
 * [UX-LOCK] Copy "Profesional no capacitado" + "Asignar servicio y continuar" — preserva
 * el lenguaje original del prompt que el owner reconoce. CEO orden 2026-05-28: prompt en
 * AMBOS modos (clasico + dinamico). Ver IAPI-REC report SD-4 misma fecha. SENTINEL_SD4_2026_05_28
 */
const ServiceWarningModal = ({
  show,
  pendingProfessional,
  selectedService,
  pendingServices,
  onCancel,
  onConfirm,
}) => {
  // R-46: determinar modo. Si llegan pendingServices (array no vacio) -> multi-service.
  // Si llega selectedService (objeto) y no pendingServices -> single. Si ninguno -> no render.
  const isMultiService = Array.isArray(pendingServices) && pendingServices.length > 0;
  const isSingle = !isMultiService && !!selectedService;

  if (!show || !pendingProfessional || (!isSingle && !isMultiService)) return null;

  const serviceNames = isMultiService
    ? pendingServices.map((s) => s.name).filter(Boolean)
    : [selectedService.name];

  // R-46: defensa contra pendingServices=[{name:null}] tras filter(Boolean) → sin nombres
  // que mostrar, el modal no aporta info; mejor no renderizar que mostrar copy roto.
  if (serviceNames.length === 0) return null;

  // R-46: singular vs plural en copy para que el owner no lea "el servicios" o similar
  const serviceWord = serviceNames.length === 1 ? 'el servicio' : 'los servicios';
  const serviceWordCap = serviceNames.length === 1 ? 'Asignar servicio' : 'Asignar servicios';
  const formattedServices = serviceNames
    .map((n) => `"${n}"`)
    .join(serviceNames.length === 2 ? ' y ' : ', ');

  return (
    <div className="swm-overlay">
      <div className="swm-card">
        <div className="swm-header">
          <span className="swm-header-icon"></span>
          <h3 className="swm-header-title">Profesional no capacitado</h3>
        </div>

        <div className="swm-body">
          <p>
            <strong>{pendingProfessional.name}</strong> no tiene asignado {serviceWord}{' '}
            <strong>{formattedServices}</strong>.
          </p>
          <p>
            Para poder asignar este profesional a horarios de{' '}
            {serviceNames.length === 1 ? 'este servicio' : 'estos servicios'}, primero debe
            tener la capacitación.
          </p>
          {/* R-46: en modo multi-service, listar explicito que se va a asignar — el owner
              tiene que ver la lista para confiar antes de confirmar. Estilos inline para
              no requerir cambios en roomSchedule.css (compartido con AddScheduleForm,
              que esta en zona prohibida para escritura). */}
          {isMultiService && serviceNames.length > 1 && (
            <ul
              style={{
                margin: '0.5rem 0 0.75rem 1.25rem',
                padding: 0,
                listStyle: 'disc',
                color: 'var(--color-text, #333)',
              }}
            >
              {serviceNames.map((name) => (
                <li key={name} style={{ marginBottom: '0.25rem' }}>
                  {name}
                </li>
              ))}
            </ul>
          )}
          <p className="swm-info-box">
            <strong>Solución:</strong> Podemos asignarle{' '}
            {serviceNames.length === 1 ? 'el servicio' : 'los servicios'} automáticamente
            ahora mismo y luego continuar con los horarios.
          </p>
        </div>

        <div className="swm-actions">
          <button onClick={onCancel} className="swm-btn-cancel">
            Cancelar
          </button>
          <button onClick={onConfirm} className="swm-btn-confirm">
            {serviceWordCap} y continuar
          </button>
        </div>
      </div>
    </div>
  );
};

export default ServiceWarningModal;
