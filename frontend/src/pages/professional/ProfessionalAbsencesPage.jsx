import React from 'react';
import ProfessionalAbsencesContent from '../../components/professional/ProfessionalAbsencesContent';

/**
 * Página dedicada para que el profesional solicite y vea sus ausencias (#23).
 * Incluye formulario de solicitud y listado con estado (Pendiente, Aprobada, Rechazada, Cancelada).
 */
const ProfessionalAbsencesPage = () => {
  return (
    <div style={{ maxWidth: 720, margin: '0 auto', padding: '1.5rem 1rem' }}>
      <h1 style={{ fontSize: '1.5rem', fontWeight: 700, marginBottom: '1.25rem', color: '#0a0a0a' }}>
        Mis ausencias
      </h1>
      <ProfessionalAbsencesContent />
    </div>
  );
};

export default ProfessionalAbsencesPage;
