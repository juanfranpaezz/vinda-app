import React, { useEffect, useState } from 'react';
import { useAuth } from '../state/AuthContext';
import { ChatSystem } from '../components/ChatSystem';
import { ownerAPI } from '../services/api/ownerAPI';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import './ChatPage.css';

/**
 * Página de mensajes para Owner y Supervisor.
 *
 * Flujo:
 * 1. Carga las sucursales de la empresa actual del usuario.
 * 2. Si hay una sola sucursal, la selecciona automáticamente.
 * 3. Si hay varias, muestra un selector.
 * 4. Una vez seleccionada, renderiza ChatSystem en modo owner/supervisor
 *    con el branchId correspondiente.
 *
 * El owner también puede usar el botón principal de chat ( en la navbar)
 * para acceder a sus chats PERSONALES como cliente.
 */
const OwnerChatPage = () => {
  const { user, currentRole, currentCompany } = useAuth();
  const [branches, setBranches] = useState([]);
  // null = Todas las sucursales (default), number = sucursal específica
  const [selectedBranchId, setSelectedBranchId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    const load = async () => {
      try {
        setLoading(true);
        const data = await ownerAPI.getBranches();
        const list = Array.isArray(data) ? data : [];
        // Filtrar por empresa activa para soportar multi-empresa (fix #18)
        const filtered = currentCompany?.companyId
          ? list.filter(b => b.companyId === currentCompany.companyId || b.company?.id === currentCompany.companyId)
          : list;
        const finalList = filtered.length > 0 ? filtered : list;
        setBranches(finalList);
        // Default: "Todas las sucursales" (null) — el owner ve todos los chats
        // Si hay 1 sucursal no auto-seleccionar; mantener null para consistencia
      } catch {
        setError('No se pudieron cargar las sucursales.');
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [currentCompany?.companyId]);

  const effectiveRole = currentRole || (user?.role ?? 'OWNER');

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
          No hay sucursales registradas para esta empresa.
        </div>
      </div>
    );
  }

  return (
    <div className="chat-page">
      <div className="chat-container">
        {/* Selector de sucursal: Todas (default) + cada sucursal */}
        <div className="chat-branch-bar">
          <span className="chat-branch-bar__label">
            Ver mensajes de:
          </span>
          <button
            onClick={() => setSelectedBranchId(null)}
            className={`chat-branch-btn${selectedBranchId === null ? ' chat-branch-btn--active' : ''}`}
          >
            Todas las sucursales
          </button>
          {branches.map((b) => (
            <button
              key={b.id}
              onClick={() => setSelectedBranchId(b.id)}
              className={`chat-branch-btn${selectedBranchId === b.id ? ' chat-branch-btn--active' : ''}`}
            >
              {b.name}
            </button>
          ))}
        </div>

        <ChatSystem
          userRole={effectiveRole}
          branchId={selectedBranchId}
        />
      </div>
    </div>
  );
};

export default OwnerChatPage;
