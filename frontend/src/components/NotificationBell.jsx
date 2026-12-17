import React, { useState, useRef, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { AlertTriangle } from 'lucide-react';
import { useNotifications } from '../state/NotificationContext';
import { showToast } from '../utils/showToast';
import { requestNotificationPermission } from '../hooks/useBrowserNotifications';
import logger from '../utils/logger';
// NEW-03 W-B10b: privacy-mode crash protection — banner dismissal state safe even when storage blocked
import { safeGetItem, safeSetItem } from '../utils/safeLocalStorage';
import './NotificationBell.css';

const BROWSER_NOTIF_BANNER_KEY = 'vinda_browser_notif_banner_dismissed';

/**
 * Componente campanita de notificaciones para el navbar.
 * 
 * Características:
 * - Badge con contador de notificaciones no leídas (max 99+)
 * - Dropdown con últimas 5 notificaciones
 * - Link a página completa de notificaciones
 * - Marcar como leída al hacer clic
 * - Indicador de conexión WebSocket
 * 
 * Aplica Single Responsibility - solo muestra notificaciones del header.
 */
const NotificationBell = () => {
  const navigate = useNavigate();
  const [isOpen, setIsOpen] = useState(false);
  const dropdownRef = useRef(null);

  // Show browser permission banner once if Notification API is available and not yet decided
  const shouldShowBanner = 'Notification' in window
    && Notification.permission === 'default'
    && !safeGetItem(BROWSER_NOTIF_BANNER_KEY);
  const [showPermissionBanner, setShowPermissionBanner] = useState(shouldShowBanner);

  const handleEnableBrowserNotifications = async () => {
    const result = await requestNotificationPermission();
    if (result === 'granted') {
      showToast('Notificaciones del navegador activadas', 'success');
    }
    // Dismiss banner regardless of outcome
    safeSetItem(BROWSER_NOTIF_BANNER_KEY, '1');
    setShowPermissionBanner(false);
  };

  const handleDismissBanner = () => {
    safeSetItem(BROWSER_NOTIF_BANNER_KEY, '1');
    setShowPermissionBanner(false);
  };

  const {
    notifications,
    unreadCount,
    isConnected,
    markAsRead,
    markAllAsRead,
  } = useNotifications();

  // Obtener últimas 5 notificaciones
  const recentNotifications = notifications.slice(0, 5);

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

    // Cerrar dropdown
    setIsOpen(false);

    // Navegar a la URL de acción si existe y es válida
    if (notification.actionUrl) {
      try {
        navigate(notification.actionUrl);
      } catch (error) {
        logger.warn('Error navigating to action URL', error);
        // Fallback seguro: no hacer nada (usuario se queda donde está)
      }
    }
  };

  /**
   * Maneja marcar todas como leídas.
   */
  const handleMarkAllAsRead = async (e) => {
    e.stopPropagation();
    try {
      const count = await markAllAsRead();
      logger.debug('[NotificationBell] Marked all as read', { count });
    } catch (error) {
      logger.error('[NotificationBell] Error marking all as read', error);
      showToast('Error al marcar todas como leídas. Por favor, intenta de nuevo.', 'error');
    }
  };

  /**
   * Navega a la página completa de notificaciones.
   */
  const handleViewAll = () => {
    setIsOpen(false);
    navigate('/notifications');
  };

  /**
   * Cierra dropdown al hacer clic fuera.
   */
  useEffect(() => {
    const handleClickOutside = (event) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target)) {
        setIsOpen(false);
      }
    };

    if (isOpen) {
      document.addEventListener('mousedown', handleClickOutside);
      return () => document.removeEventListener('mousedown', handleClickOutside);
    }
  }, [isOpen]);

  /**
   * Formatea fecha relativa.
   */
  const formatRelativeTime = (dateString) => {
    const date = new Date(dateString);
    const now = new Date();
    const diffMs = now - date;
    const diffMins = Math.floor(diffMs / 60000);
    const diffHours = Math.floor(diffMs / 3600000);
    const diffDays = Math.floor(diffMs / 86400000);

    if (diffMins < 1) return 'Ahora';
    if (diffMins < 60) return `Hace ${diffMins} min`;
    if (diffHours < 24) return `Hace ${diffHours} h`;
    if (diffDays < 7) return `Hace ${diffDays} d`;
    return date.toLocaleDateString('es-AR', { day: 'numeric', month: 'short' });
  };

  return (
    <div className="notification-bell" ref={dropdownRef}>
      {/* Botón campanita */}
      <button
        className="notification-bell-button"
        onClick={() => setIsOpen(!isOpen)}
        aria-label="Notificaciones"
      >
        {/* Icono campanita */}
        <svg
          className="notification-bell-icon"
          fill="none"
          stroke="currentColor"
          viewBox="0 0 24 24"
          xmlns="http://www.w3.org/2000/svg"
        >
          <path
            strokeLinecap="round"
            strokeLinejoin="round"
            strokeWidth={2}
            d="M15 17h5l-1.405-1.405A2.032 2.032 0 0118 14.158V11a6.002 6.002 0 00-4-5.659V5a2 2 0 10-4 0v.341C7.67 6.165 6 8.388 6 11v3.159c0 .538-.214 1.055-.595 1.436L4 17h5m6 0v1a3 3 0 11-6 0v-1m6 0H9"
          />
        </svg>

        {/* Badge contador */}
        {unreadCount > 0 && (
          <span className="notification-bell-badge">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}

        {/* Indicador de conexión WebSocket */}
        {!isConnected && (
          <span className="notification-bell-disconnected" title="Desconectado">
            <AlertTriangle className="vinda-icon" size={12} />
          </span>
        )}
      </button>

      {/* Dropdown */}
      {isOpen && (
        <div className="notification-bell-dropdown">
          {/* Header */}
          <div className="notification-bell-dropdown-header">
            <h3 className="notification-bell-dropdown-title">Notificaciones</h3>
            {unreadCount > 0 && (
              <button
                className="notification-bell-mark-all"
                onClick={handleMarkAllAsRead}
              >
                Marcar todas como leídas
              </button>
            )}
          </div>

          {/* Banner: activar notificaciones del navegador (una sola vez) */}
          {showPermissionBanner && (
            <div className="notification-bell-permission-banner">
              <span>Activar notificaciones del navegador</span>
              <div className="notification-bell-permission-banner-actions">
                <button
                  className="notification-bell-permission-enable"
                  onClick={handleEnableBrowserNotifications}
                >
                  Activar
                </button>
                <button
                  className="notification-bell-permission-dismiss"
                  onClick={handleDismissBanner}
                  aria-label="Descartar"
                >
                  &times;
                </button>
              </div>
            </div>
          )}

          {/* Lista de notificaciones */}
          <div className="notification-bell-dropdown-list">
            {recentNotifications.length === 0 ? (
              <div className="notification-bell-empty">
                <p>No tenés notificaciones</p>
              </div>
            ) : (
              recentNotifications.map((notification) => (
                <div
                  key={notification.id}
                  className={`notification-bell-item ${
                    !notification.isRead ? 'notification-bell-item-unread' : ''
                  }`}
                  onClick={() => handleNotificationClick(notification)}
                >
                  {/* Dot indicador de no leída */}
                  {!notification.isRead && (
                    <span className="notification-bell-item-dot" />
                  )}

                  <div className="notification-bell-item-content">
                    <h4 className="notification-bell-item-title">
                      {notification.title}
                    </h4>
                    <p className="notification-bell-item-message">
                      {notification.message}
                    </p>
                    <span className="notification-bell-item-time">
                      {formatRelativeTime(notification.createdAt)}
                    </span>
                  </div>
                </div>
              ))
            )}
          </div>

          {/* Footer */}
          {notifications.length > 0 && (
            <div className="notification-bell-dropdown-footer">
              <button
                className="notification-bell-view-all"
                onClick={handleViewAll}
              >
                Ver todas las notificaciones
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default NotificationBell;
