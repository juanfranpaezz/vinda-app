import React from 'react';
import Modal from '../ui/Modal';
import ProfessionalAbsencesContent from './ProfessionalAbsencesContent';

/**
 * Modal para gestionar ausencias del profesional (#23).
 * Usado desde Mi Calendario (botón "Registrar ausencia").
 */
const AbsenceModal = ({ isOpen, onClose }) => {
  const footer = (
    <div style={{ display: 'flex', gap: '0.75rem', justifyContent: 'flex-end' }}>
      <button
        type="button"
        style={{ padding: '0.55rem 1.25rem', background: '#fff', color: '#333', border: '1px solid #ccc', borderRadius: '4px', cursor: 'pointer', fontSize: '0.9rem' }}
        onClick={onClose}
      >
        Cerrar
      </button>
    </div>
  );

  return (
    <Modal isOpen={isOpen} onClose={onClose} title="Mis ausencias" footer={footer}>
      <ProfessionalAbsencesContent />
    </Modal>
  );
};

export default AbsenceModal;
