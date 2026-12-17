import React, { useEffect, useState } from 'react';
import { ChatSystem } from '../components/ChatSystem';
import { api } from '../services/httpClient';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import './ChatPage.css';

const ProfessionalChatPage = () => {
  const [branches, setBranches] = useState([]);
  const [selectedBranchId, setSelectedBranchId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    const load = async () => {
      try {
        setLoading(true);
        const list = await api.get('/chat/professional/branches');
        setBranches(list);
        if (list.length === 1) setSelectedBranchId(list[0].id);
      } catch {
        setError('No se pudieron cargar las sucursales.');
      } finally {
        setLoading(false);
      }
    };
    load();
  }, []);

  if (loading) {
    return (
      <div className="chat-page">
        <div className="chat-container chat-container--loading">
          <LoadingSpinnerBlock minHeight="280px" />
        </div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="chat-page">
        <div className="chat-container chat-container--error">{error}</div>
      </div>
    );
  }

  if (branches.length === 0) {
    return (
      <div className="chat-page">
        <div className="chat-container chat-container--empty">
          No tenés acceso al chat de ninguna sucursal. El dueño de la empresa debe habilitarlo.
        </div>
      </div>
    );
  }

  return (
    <div className="chat-page">
      <div className="chat-container">
        {branches.length > 1 && (
          <div className="chat-branch-bar">
            <span className="chat-branch-bar__label">
              Ver mensajes de:
            </span>
            {branches.map((b) => (
              <button
                key={b.id}
                onClick={() => setSelectedBranchId(b.id)}
                className={`chat-branch-btn${selectedBranchId === b.id ? ' chat-branch-btn--active' : ''}`}
              >
                {b.name}
                {b.companyName && (
                  <span className="chat-branch-btn__company">
                    ({b.companyName})
                  </span>
                )}
              </button>
            ))}
          </div>
        )}

        {selectedBranchId ? (
          <ChatSystem userRole="PROFESSIONAL" branchId={selectedBranchId} />
        ) : (
          <div className="chat-no-branch">
            Seleccioná una sucursal para ver sus conversaciones
          </div>
        )}
      </div>
    </div>
  );
};

export default ProfessionalChatPage;
