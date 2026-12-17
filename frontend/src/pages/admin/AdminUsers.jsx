import React, { useState, useEffect, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './AdminUsers.css';
import C from '../../constants/colors';

const ROLE_LABELS = {
  CLIENT: 'Cliente',
  ADMINISTRATOR: 'Admin',
  PROFESSIONAL: 'Profesional',
  OWNER: 'Dueño',
  SUPERVISOR: 'Supervisor',
};

const formatDate = (dateStr) => {
  if (!dateStr) return '—';
  return new Date(dateStr).toLocaleDateString('es-AR', {
    day: '2-digit', month: '2-digit', year: 'numeric',
  });
};

export default function AdminUsers() {
  const navigate = useNavigate();

  const [users, setUsers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [verifiedFilter, setVerifiedFilter] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const PAGE_SIZE = 20;

  const loadUsers = useCallback(async () => {
    setLoading(true);
    try {
      const params = {
        page,
        size: PAGE_SIZE,
        ...(search.trim() && { search: search.trim() }),
        ...(roleFilter && { role: roleFilter }),
        ...(statusFilter !== '' && { active: statusFilter === 'active' }),
        ...(verifiedFilter !== '' && { verified: verifiedFilter === 'yes' }),
      };
      const data = await adminAPI.getUsers(params);
      setUsers(data.content || []);
      setTotalPages(data.totalPages || 0);
      setTotalElements(data.totalElements || 0);
    } catch (err) {
      logger.error('Error al cargar usuarios', err);
      showToast('Error al cargar usuarios', 'error');
    } finally {
      setLoading(false);
    }
  }, [page, search, roleFilter, statusFilter, verifiedFilter]);

  useEffect(() => { loadUsers(); }, [loadUsers]);

  // Reset page on filter change
  const handleSearchChange = (val) => { setPage(0); setSearch(val); };
  const handleRoleChange = (val) => { setPage(0); setRoleFilter(val); };
  const handleStatusChange = (val) => { setPage(0); setStatusFilter(val); };
  const handleVerifiedChange = (val) => { setPage(0); setVerifiedFilter(val); };

  const roleBadgeStyle = (role) => ({
    display: 'inline-block',
    padding: '2px 8px',
    borderRadius: 12,
    fontSize: 11,
    fontWeight: 600,
    // WAVE-C2 fix CAT05-V024 (audit 2026-04-25): bg a tokens semánticos
    background: role === 'ADMINISTRATOR' ? 'var(--color-error-bg)' : 'var(--color-info-bg)',
    color: role === 'ADMINISTRATOR' ? C.red : C.blue,
  });

  return (
    <div className="au-container">
      <div className="au-header">
        <div>
          <h1 className="au-title">Usuarios</h1>
          <p className="au-subtitle">{totalElements} usuarios en total</p>
        </div>
      </div>

      {/* Filtros */}
      <div className="au-filters">
        <input
          className="au-search"
          type="text"
          placeholder="Buscar por email o nombre..."
          value={search}
          onChange={(e) => handleSearchChange(e.target.value)}
        />
        <select className="au-select" value={roleFilter} onChange={(e) => handleRoleChange(e.target.value)}>
          <option value="">Todos los roles</option>
          <option value="CLIENT">Cliente</option>
          <option value="ADMINISTRATOR">Administrador</option>
          <option value="PROFESSIONAL">Profesional</option>
          <option value="OWNER">Dueño</option>
        </select>
        <select className="au-select" value={statusFilter} onChange={(e) => handleStatusChange(e.target.value)}>
          <option value="">Todos los estados</option>
          <option value="active">Activo</option>
          <option value="inactive">Inactivo</option>
        </select>
        <select className="au-select" value={verifiedFilter} onChange={(e) => handleVerifiedChange(e.target.value)}>
          <option value="">Verificado: Todos</option>
          <option value="yes">Verificado: Sí</option>
          <option value="no">Verificado: No</option>
        </select>
      </div>

      {/* Tabla */}
      {loading ? (
        <LoadingSpinnerBlock minHeight="240px" />
      ) : users.length === 0 ? (
        <div className="au-empty">
          <p>No se encontraron usuarios</p>
          {search && <p className="au-empty-search">Probá con otro término de búsqueda</p>}
        </div>
      ) : (
        <div className="au-table-wrap">
          <table className="au-table">
            <thead>
              <tr>
                <th>Email</th>
                <th>Nombre</th>
                <th>Rol</th>
                <th>Verificado</th>
                <th>Activo</th>
                <th>Último login</th>
                <th>Registrado</th>
              </tr>
            </thead>
            <tbody>
              {users.map((u) => (
                <tr
                  key={u.id}
                  className="au-row"
                  onClick={() => navigate(`/admin/users/${u.id}`)}
                >
                  <td className="au-email">{u.email}</td>
                  <td>{u.fullName || '—'}</td>
                  <td>
                    <span style={roleBadgeStyle(u.role)}>
                      {ROLE_LABELS[u.role] || u.role || '—'}
                    </span>
                  </td>
                  <td>
                    <span className={u.emailVerified ? 'au-check' : 'au-cross'}>
                      {u.emailVerified ? '' : ''}
                    </span>
                  </td>
                  <td>
                    <span className={`au-dot ${u.active ? 'au-dot-green' : 'au-dot-red'}`} />
                    <span className="au-td-sm">
                      {u.active ? 'Activo' : 'Inactivo'}
                    </span>
                  </td>
                  <td className="au-td-sm">{formatDate(u.lastLoginAt)}</td>
                  <td className="au-td-sm">{formatDate(u.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* Paginación */}
      {totalPages > 1 && (
        <div className="au-pagination">
          <button
            className="au-page-btn"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
          >
            ← Anterior
          </button>
          <span className="au-page-info">
            Página {page + 1} de {totalPages}
          </span>
          <button
            className="au-page-btn"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((p) => p + 1)}
          >
            Siguiente →
          </button>
        </div>
      )}
    </div>
  );
}
