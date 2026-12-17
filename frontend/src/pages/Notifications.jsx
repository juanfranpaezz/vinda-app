import React, { useState, useEffect } from 'react';
import { Users, Calendar, RefreshCw, Bell, Trash2 } from 'lucide-react';
import { useNotifications } from '../state/NotificationContext';
import { useNavigate } from 'react-router-dom';
import { showToast } from '../utils/showToast';
import { showConfirm } from '../utils/showConfirm';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import logger from '../utils/logger';
import './Notifications.css';

// WhatsApp green — isolated to avoid polluting app palette
const WA_GREEN = '#25D366';

const WhatsAppNotificationAction = ({ waUrl, label }) => {
  if (!waUrl) return null;
  return (
    <a
      href={waUrl}
      target="_blank"
      rel="noopener noreferrer"
      onClick={(e) => e.stopPropagation()}
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: '0.3rem',
        background: WA_GREEN,
        color: '#fff',
        padding: '0.3rem 0.7rem',
        borderRadius: 5,
        fontWeight: 600,
        fontSize: '0.75rem',
        textDecoration: 'none',
        marginTop: '0.4rem',
      }}
    >
      <svg width={13} height={13} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
        <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
      </svg>
      {label}
    </a>
  );
};

/**
 * Página completa de notificaciones.
 * 
 * Características:
 * - Lista completa de notificaciones (paginada)
 * - Filtros: Todas, No leídas, Por tipo
 * - Marcar como leída
 * - Marcar todas como leídas
 * - Eliminar notificación
 * - Navegación a acción de notificación
 * 
 * Aplica Single Responsibility - solo muestra y gestiona notificaciones.
 */
const Notifications = () => {
  const navigate = useNavigate();
  const {
    notifications,
    unreadCount,
    loading,
    loadNotifications,
    markAsRead,
    markAllAsRead,
    deleteNotification,
  } = useNotifications();

  const [filter, setFilter] = useState('all'); // all, unread, invitations
  const [filteredNotifications, setFilteredNotifications] = useState([]);

  /**
   * Filtra notificaciones según el filtro activo.
   */
  useEffect(() => {
    let filtered = notifications;

    if (filter === 'unread') {
      filtered = notifications.filter(n => !n.isRead);
    } else if (filter === 'invitations') {
      filtered = notifications.filter(n => n.type === 'PROFESSIONAL_INVITATION');
    }

    setFilteredNotifications(filtered);
  }, [notifications, filter]);

  /**
   * Maneja clic en notificación.
   */
  const handleNotificationClick = async (notification) => {
    // Marcar como leída
    if (!notification.isRead) {
      try {
        await markAsRead(notification.id);
      } catch (error) {
        logger.error('Error marking notification as read', error);
      }
    }

    // Navegar a la URL de acción si existe y es válida
    if (notification.actionUrl) {
      try {
        navigate(notification.actionUrl);
      } catch (error) {
        logger.warn('Error navigating to action URL', error);
        // Fallback seguro: no hacer nada (usuario se queda en /notifications)
      }
    }
  };

  /**
   * Maneja eliminar notificación.
   */
  const handleDelete = async (notificationId, e) => {
    e.stopPropagation();
    
    if (await showConfirm('¿Estás seguro de que quieres eliminar esta notificación?', { title: 'Eliminar notificación', confirmText: 'Eliminar', danger: true })) {
      try {
        await deleteNotification(notificationId);
      } catch (error) {
        logger.error('Error deleting notification', error);
        showToast('Error al eliminar la notificación', 'error');
      }
    }
  };

  /**
   * Maneja marcar todas como leídas.
   */
  const handleMarkAllAsRead = async () => {
    try {
      const count = await markAllAsRead();
      if (count > 0) {
        logger.debug('[Notifications] Marked all as read', { count });
      }
    } catch (error) {
      logger.error('[Notifications] Error marking all as read', error);
      showToast('Error al marcar todas las notificaciones como leídas. Por favor, intenta de nuevo.', 'error');
    }
  };

  /**
   * Formatea fecha completa.
   */
  const formatFullDate = (dateString) => {
    const date = new Date(dateString);
    return date.toLocaleString('es-AR', {
      day: 'numeric',
      month: 'long',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  };

  /**
   * Obtiene el ícono según el tipo de notificación.
   */
  const getNotificationIcon = (type) => {
    switch (type) {
      case 'PROFESSIONAL_INVITATION':
        return <Users className="vinda-icon" size={20} />;
      case 'APPOINTMENT_REMINDER':
        return <Calendar className="vinda-icon" size={20} />;
      case 'PERSONAL_EVENT_REMINDER':
        return <Calendar className="vinda-icon" size={20} />;
      case 'FRIEND_REQUEST_RECEIVED':
      case 'FRIEND_REQUEST_ACCEPTED':
        return <Users className="vinda-icon" size={20} />;
      case 'COORDINATION_INVITE':
      case 'COORDINATION_PROPOSAL':
      case 'COORDINATION_COUNTER':
      case 'COORDINATION_CONFIRMED':
      case 'COORDINATION_CANCELLED':
        return <Calendar className="vinda-icon" size={20} />;
      case 'APPOINTMENT_CONFIRMED':
        return '';
      case 'APPOINTMENT_CANCELLED':
        return '';
      case 'SCHEDULE_CHANGED':
        return <RefreshCw className="vinda-icon" size={20} />;
      case 'SYSTEM_MESSAGE':
        return 'ℹ';
      default:
        return <Bell className="vinda-icon" size={20} />;
    }
  };

  return (
    <div className="notifications-page">
      {/* Header */}
      <div className="notifications-header">
        <h1 className="notifications-title">Notificaciones</h1>
        
        {unreadCount > 0 && (
          <button
            className="notifications-mark-all-btn"
            onClick={handleMarkAllAsRead}
          >
            Marcar todas como leídas ({unreadCount})
          </button>
        )}
      </div>

      {/* Filtros */}
      <div className="notifications-filters">
        <button
          className={`notifications-filter-btn ${filter === 'all' ? 'active' : ''}`}
          onClick={() => setFilter('all')}
        >
          Todas ({notifications.length})
        </button>
        <button
          className={`notifications-filter-btn ${filter === 'unread' ? 'active' : ''}`}
          onClick={() => setFilter('unread')}
        >
          No leídas ({unreadCount})
        </button>
        <button
          className={`notifications-filter-btn ${filter === 'invitations' ? 'active' : ''}`}
          onClick={() => setFilter('invitations')}
        >
          Invitaciones
        </button>
      </div>

      {/* Lista de notificaciones */}
      <div className="notifications-list">
        {loading ? (
          <div className="notifications-loading">
            <LoadingSpinnerBlock minHeight="200px" />
          </div>
        ) : filteredNotifications.length === 0 ? (
          <div className="notifications-empty">
            <div className="notifications-empty-icon"><Bell className="vinda-icon" size={48} /></div>
            <h2>No tenés notificaciones</h2>
            <p>
              {filter === 'unread'
                ? 'Todas tus notificaciones están leídas'
                : filter === 'invitations'
                ? 'No tenés invitaciones'
                : 'Cuando recibas notificaciones, van a aparecer acá'}
            </p>
          </div>
        ) : (
          filteredNotifications.map((notification) => (
            <div
              key={notification.id}
              className={`notification-card ${
                !notification.isRead ? 'notification-card-unread' : ''
              } ${notification.expired ? 'notification-card-expired' : ''}`}
              onClick={() => handleNotificationClick(notification)}
            >
              {/* Indicador de no leída */}
              {!notification.isRead && (
                <div className="notification-card-unread-indicator" />
              )}

              {/* Icono */}
              <div className="notification-card-icon">
                {getNotificationIcon(notification.type)}
              </div>

              {/* Contenido */}
              <div className="notification-card-content">
                <h3 className="notification-card-title">{notification.title}</h3>
                <p className="notification-card-message">{notification.message}</p>

                {/* WhatsApp action links — shown when reminder data includes wa.me URLs */}
                {notification.data?.whatsappBusinessUrl && (
                  <WhatsAppNotificationAction
                    waUrl={notification.data.whatsappBusinessUrl}
                    label="Contactar al negocio por WhatsApp"
                  />
                )}
                {notification.data?.whatsappClientUrl && (
                  <WhatsAppNotificationAction
                    waUrl={notification.data.whatsappClientUrl}
                    label="Recordar al cliente por WhatsApp"
                  />
                )}

                <div className="notification-card-meta">
                  <span className="notification-card-date">
                    {formatFullDate(notification.createdAt)}
                  </span>

                  {notification.expired && (
                    <span className="notification-card-expired-badge">Expirada</span>
                  )}

                  {notification.actionRequired && !notification.expired && (
                    <span className="notification-card-action-badge">Requiere acción</span>
                  )}
                </div>
              </div>

              {/* Acciones */}
              <div className="notification-card-actions">
                <button
                  className="notification-card-delete-btn"
                  onClick={(e) => handleDelete(notification.id, e)}
                  title="Eliminar"
                >
                  <Trash2 className="vinda-icon" size={16} />
                </button>
              </div>
            </div>
          ))
        )}
      </div>
    </div>
  );
};

export default Notifications;
