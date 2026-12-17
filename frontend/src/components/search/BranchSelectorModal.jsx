import React, { useState, useEffect } from 'react';
import Modal from '../ui/Modal';
import LoadingSpinner from '../ui/LoadingSpinner';
import { publicCompaniesAPI } from '../../services/api/publicCompaniesAPI';
import './BranchSelectorModal.css';

/**
 * Modal para elegir una sucursal de una empresa.
 * Usado desde la tarjeta de empresa en el buscador ("Sacar turno").
 */
const BranchSelectorModal = ({ isOpen, onClose, companyId, companyName, onSelectBranch }) => {
  const [branches, setBranches] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    if (!isOpen || !companyId) {
      setBranches([]);
      setError(null);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    publicCompaniesAPI
      .getBranches(companyId)
      .then((data) => {
        if (!cancelled) setBranches(Array.isArray(data) ? data : []);
      })
      .catch((err) => {
        if (!cancelled) setError(err.message || 'Error al cargar sucursales');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => { cancelled = true; };
  }, [isOpen, companyId]);

  const handleSelect = (branch) => {
    const branchData = {
      id: branch.id,
      name: branch.name,
      address: branch.address,
      country: branch.country,
      state: branch.state,
      city: branch.city,
      phone: branch.phone,
      isVirtual: branch.isVirtual,
      // BUG FIX 2026-05-29: este modal arma un branch shallow para pasar a BookingConfirmation.
      // Si omitimos meetingUrl, VirtualSessionCard cae siempre al empty state aun con link real
      // en backend. Mismo bug que PublicBranchController, esta vez en cliente.
      // NOTA 2026-05-29: PublicCompanyController.getCompanyBranches todavía NO devuelve meetingUrl
      // en su builder (ver controller publicapi). Cuando entren clientes por este flujo
      // "buscar empresa → elegir sucursal", branch.meetingUrl seguirá undefined hasta que se fixee
      // backend. El campo lo propagamos igual para que no haga falta volver acá cuando back lo agregue.
      meetingUrl: branch.meetingUrl,
      timezone: branch.timezone,
      isActive: branch.isActive,
      // BUG FIX 2026-05-29: propagar campos del company necesarios para el flujo manual-confirm
      // de Laura (BranchBookingModal lee company.manualConfirmationRequired para bifurcar la
      // state machine; sin ese flag siempre cae al flujo legacy aun cuando la empresa lo activó).
      // Backend ya los devuelve en branch.company (PublicCompanyController.getCompanyBranches
      // → CompanyBasicInfo: username + manualConfirmationRequired + bookingWelcomeMessage).
      // Este shallow copy los preserva al subir al consumer (UnifiedSearchPage.handleBranchSelected
      // → setSelectedCompany → BranchBookingModal company prop).
      company: branch.company
        ? {
            id: branch.company.id,
            name: branch.company.name,
            username: branch.company.username,
            manualConfirmationRequired: branch.company.manualConfirmationRequired,
            bookingWelcomeMessage: branch.company.bookingWelcomeMessage,
          }
        : { id: companyId, name: companyName },
    };
    onSelectBranch(branchData);
    onClose();
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} title={`Elegir sucursal · ${companyName || 'Empresa'}`}>
      {loading && (
        <div className="bsm-loading">
          <LoadingSpinner />
        </div>
      )}
      {error && (
        <p className="bsm-error">{error}</p>
      )}
      {!loading && !error && branches.length === 0 && (
        <p className="bsm-empty">No hay sucursales disponibles.</p>
      )}
      {!loading && branches.length > 0 && (
        <ul className="bsm-list">
          {branches.map((branch) => (
            <li key={branch.id}>
              <button
                type="button"
                onClick={() => handleSelect(branch)}
                className="bsm-btn"
              >
                <span className="bsm-btn__name">{branch.name}</span>
                {branch.address && (
                  <div className="bsm-btn__address">
                     {branch.address}
                  </div>
                )}
              </button>
            </li>
          ))}
        </ul>
      )}
    </Modal>
  );
};

export default BranchSelectorModal;
