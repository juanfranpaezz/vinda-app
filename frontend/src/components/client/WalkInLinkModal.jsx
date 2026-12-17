import React, { useState, useEffect } from 'react';
import Modal from '../ui/Modal';
import Button from '../ui/Button';
import { showToast } from '../../utils/showToast';
import { getWalkInMatches, linkWalkIns } from '../../services/api/walkInAPI';
import './WalkInLinkModal.css';

const WalkInLinkModal = ({ isOpen, onClose, onComplete }) => {
  const [matches, setMatches] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selections, setSelections] = useState({});
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (isOpen) {
      loadMatches();
    }
  }, [isOpen]);

  const loadMatches = async () => {
    setLoading(true);
    try {
      const res = await getWalkInMatches();
      const data = res.data || [];
      setMatches(data);
      const initial = {};
      data.forEach(m => { initial[m.id] = true; });
      setSelections(initial);
    } catch {
      setMatches([]);
    } finally {
      setLoading(false);
    }
  };

  const handleToggle = (id) => {
    setSelections(prev => ({ ...prev, [id]: !prev[id] }));
  };

  const handleSubmit = async () => {
    setSubmitting(true);
    try {
      const linkIds = Object.entries(selections)
        .filter(([, checked]) => checked)
        .map(([id]) => Number(id));
      const declineIds = Object.entries(selections)
        .filter(([, checked]) => !checked)
        .map(([id]) => Number(id));

      await linkWalkIns({
        linkWalkInClientIds: linkIds,
        declineWalkInClientIds: declineIds,
      });

      if (linkIds.length > 0) {
        showToast(`Se vincularon ${linkIds.length} registro(s) a tu cuenta`, 'success');
      }
      onComplete?.();
      onClose();
    } catch {
      showToast('Error al vincular registros', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleSkip = async () => {
    setSubmitting(true);
    try {
      const allIds = matches.map(m => m.id);
      await linkWalkIns({
        linkWalkInClientIds: [],
        declineWalkInClientIds: allIds,
      });
      onComplete?.();
      onClose();
    } catch {
      onClose();
    } finally {
      setSubmitting(false);
    }
  };

  if (!isOpen || matches.length === 0) return null;

  const groupedByCompany = {};
  matches.forEach(m => {
    const key = m.companyId || 'unknown';
    if (!groupedByCompany[key]) {
      groupedByCompany[key] = { companyName: m.companyName || `Empresa #${m.companyId}`, items: [] };
    }
    groupedByCompany[key].items.push(m);
  });

  return (
    <Modal
      isOpen={isOpen}
      onClose={handleSkip}
      title="Historial encontrado"
      footer={
        <div className="wilm-footer">
          <Button variant="secondary" onClick={handleSkip} disabled={submitting}>
            Omitir
          </Button>
          <Button onClick={handleSubmit} disabled={submitting}>
            {submitting ? 'Vinculando...' : 'Vincular seleccionados'}
          </Button>
        </div>
      }
    >
      {loading ? (
        <p className="wilm-loading">Buscando...</p>
      ) : (
        <div>
          <p className="wilm-intro">
            Detectamos que ya fuiste atendido en estos negocios. Seleccioná cuáles
            querés vincular a tu cuenta para ver tu historial de turnos.
          </p>
          {Object.values(groupedByCompany).map(group => (
            <div key={group.companyName} className="wilm-group">
              <h4 className="wilm-group-title">
                {group.companyName}
              </h4>
              {group.items.map(item => (
                <label
                  key={item.id}
                  className={`wilm-item${selections[item.id] ? ' wilm-item--selected' : ''}`}
                >
                  <input
                    type="checkbox"
                    checked={!!selections[item.id]}
                    onChange={() => handleToggle(item.id)}
                  />
                  <div>
                    <div className="wilm-item__name">{item.fullName}</div>
                    {item.phone && <div className="wilm-item__phone">{item.phone}</div>}
                  </div>
                </label>
              ))}
            </div>
          ))}
        </div>
      )}
    </Modal>
  );
};

export default WalkInLinkModal;
