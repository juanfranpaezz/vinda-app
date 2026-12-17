import React, { createContext, useContext, useState, useEffect, useCallback, useRef } from 'react';
import { notificationWebSocket } from '../services/websocket/notificationWebSocket';
import * as notificationAPI from '../services/api/notificationAPI';
import { useAuth } from './AuthContext';
import logger from '../utils/logger';
import { showBrowserNotification } from '../hooks/useBrowserNotifications';

/**
 * Context para gestión de notificaciones en tiempo real.
 * 
 * Responsabilidades:
 * - Gestión de estado global de notificaciones
 * - Conexión/desconexión WebSocket
 * - Recepción de notificaciones en tiempo real
 * - API calls para operaciones CRUD
 * - Contador de notificaciones no leídas
 * 
 * Aplica Observer Pattern - componentes se suscriben y reciben actualizaciones.
 * Aplica Single Responsibility - solo maneja notificaciones.
 */

const NotificationContext = createContext();

export const NotificationProvider = ({ children }) => {
  const { user, isAuthenticated, token } = useAuth();
  const [notifications, setNotifications] = useState([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [isConnected, setIsConnected] = useState(false);
  const [isReconnecting, setIsReconnecting] = useState(false);
  const [loading, setLoading] = useState(false);
  const isConnecting = useRef(false);
  const disconnectedSinceRef = useRef(null);
  const reconnectingTimerRef = useRef(null);

  /**
   *  FIX: Carga notificaciones desde la API con manejo de rate limiting.
   */
  const loadNotifications = useCallback(async (options = {}) => {
    if (!isAuthenticated) return;

    setLoading(true);
    try {
      const response = await notificationAPI.getNotifications(options);
      setNotifications(response.content || []);
    } catch (error) {
      //  FIX: Si es error 429, no loguear como error crítico
      if (error.status === 429 || error.isRateLimit) {
        logger.warn('Rate limit reached while loading notifications, will retry later', error);
      } else {
        logger.error('Error loading notifications', error);
      }
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated]);

  /**
   *  FIX: Actualiza el contador de no leídas con manejo de rate limiting.
   */
  const updateUnreadCount = useCallback(async () => {
    if (!isAuthenticated) {
      setUnreadCount(0);
      return;
    }

    try {
      const response = await notificationAPI.getUnreadCount();
      // Backend devuelve { count: number }
      const count = typeof response === 'object' && response.count !== undefined 
        ? response.count 
        : response;
      setUnreadCount(count);
      logger.debug('Unread count updated', { count });
    } catch (error) {
      //  FIX: Si es error 429, no loguear como error crítico
      if (error.status === 429 || error.isRateLimit) {
        logger.warn('Rate limit reached while updating unread count, will retry later', error);
      } else {
        logger.error('Error updating unread count', error);
      }
    }
  }, [isAuthenticated]);

  /**
   * Actualiza el título de la pestaña con el contador de no leídas.
   */
  useEffect(() => {
    document.title = unreadCount > 0 ? `(${unreadCount}) VINDA` : 'VINDA';
  }, [unreadCount]);

  /**
   * Maneja notificación recibida por WebSocket.
   */
  const handleNotificationReceived = useCallback((notification) => {
    logger.info('New notification received', { id: notification.id });

    // Agregar al inicio de la lista
    setNotifications(prev => [notification, ...prev]);

    // Incrementar contador si no leída
    if (!notification.isRead) {
      setUnreadCount(prev => prev + 1);
    }

    // Show native browser notification if permission was previously granted
    showBrowserNotification(notification);
  }, []);

  /**
   * Conecta al WebSocket.
   */
  const connectWebSocket = useCallback(() => {
    if (!isAuthenticated || !user || !token || isConnecting.current) {
      return;
    }

    if (notificationWebSocket.isConnected()) {
      logger.info('WebSocket already connected');
      setIsConnected(true);
      return;
    }

    isConnecting.current = true;
    logger.info('Connecting to notification WebSocket', { userId: user.id });

    try {
      // Conectar WebSocket
      notificationWebSocket.connect(token, user.id);

      // Registrar handler de mensajes
      const unsubscribe = notificationWebSocket.onMessage(handleNotificationReceived);

      // Registrar handler de conexión
      const unsubscribeConnect = notificationWebSocket.onConnect(() => {
        setIsConnected(true);
        setIsReconnecting(false);
        disconnectedSinceRef.current = null;
        if (reconnectingTimerRef.current) {
          clearTimeout(reconnectingTimerRef.current);
          reconnectingTimerRef.current = null;
        }
        logger.info('WebSocket connected');
      });

      // Registrar handler de desconexión
      const unsubscribeDisconnect = notificationWebSocket.onDisconnect(() => {
        setIsConnected(false);
        logger.warn('WebSocket disconnected');
        // Show "Reconectando..." indicator after 5 seconds of disconnect
        disconnectedSinceRef.current = Date.now();
        if (reconnectingTimerRef.current) clearTimeout(reconnectingTimerRef.current);
        reconnectingTimerRef.current = setTimeout(() => {
          setIsReconnecting(true);
        }, 5000);
      });

      // Cleanup function
      return () => {
        unsubscribe();
        unsubscribeConnect();
        unsubscribeDisconnect();
      };
    } finally {
      isConnecting.current = false;
    }
  }, [isAuthenticated, user, token, handleNotificationReceived]);

  /**
   * Desconecta del WebSocket.
   */
  const disconnectWebSocket = useCallback(() => {
    logger.info('Disconnecting from notification WebSocket');
    notificationWebSocket.disconnect();
    setIsConnected(false);
  }, []);

  /**
   * Marca una notificación como leída.
   */
  const markAsRead = useCallback(async (notificationId) => {
    try {
      const updated = await notificationAPI.markAsRead(notificationId);

      // Actualizar en lista local
      setNotifications(prev =>
        prev.map(notif =>
          notif.id === notificationId ? updated : notif
        )
      );

      // Decrementar contador
      setUnreadCount(prev => Math.max(0, prev - 1));

      return updated;
    } catch (error) {
      logger.error('Error marking notification as read', error);
      throw error;
    }
  }, []);

  /**
   * Marca todas las notificaciones como leídas.
   */
  const markAllAsRead = useCallback(async () => {
    try {
      logger.debug('[NotificationContext] Marking all as read...');
      const result = await notificationAPI.markAllAsRead();
      logger.debug('[NotificationContext] Marked notifications as read', { count: result });

      // Actualizar todas en lista local
      setNotifications(prev =>
        prev.map(notif => ({
          ...notif,
          isRead: true,
          readAt: new Date().toISOString(),
        }))
      );

      // Resetear contador
      setUnreadCount(0);
      
      return result;
    } catch (error) {
      logger.error('Error marking all as read', error);
      throw error; // Propagar el error
    }
  }, []);

  /**
   * Elimina una notificación.
   */
  // F13: Removed `notifications` from deps array. Previous version closed over the
  // notifications array, causing this callback to be recreated on EVERY notification
  // change → all consumers re-render → also stale closure if `find()` ran after a
  // concurrent mutation. Now uses functional setState to read the freshest list,
  // and computes the unread decrement INSIDE the filter so it's atomic per-id.
  const deleteNotification = useCallback(async (notificationId) => {
    try {
      await notificationAPI.deleteNotification(notificationId);

      let wasUnread = false;
      setNotifications(prev => {
        // Atomic: locate and decide unread status from the SAME snapshot we filter from.
        const target = prev.find(n => n.id === notificationId);
        wasUnread = !!(target && !target.isRead);
        return prev.filter(notif => notif.id !== notificationId);
      });

      if (wasUnread) {
        setUnreadCount(prev => Math.max(0, prev - 1));
      }
    } catch (error) {
      logger.error('Error deleting notification', error);
      throw error;
    }
  }, []);

  //  FIX: Ref para evitar múltiples conexiones simultáneas
  const connectionTimeoutRef = useRef(null);
  const lastConnectionAttemptRef = useRef(0);
  const wsHandlerCleanupRef = useRef(null); // Stores unsubscribe functions from connectWebSocket
  const CONNECTION_COOLDOWN = 5000; // 5 segundos entre intentos de conexión

  /**
   *  FIX: Efecto: Conectar WebSocket cuando el usuario se autentica.
   * Con throttling para evitar múltiples conexiones simultáneas.
   * WebSocket handler cleanup is stored in wsHandlerCleanupRef to prevent memory leaks.
   */
  useEffect(() => {
    // Limpiar timeout anterior si existe
    if (connectionTimeoutRef.current) {
      clearTimeout(connectionTimeoutRef.current);
      connectionTimeoutRef.current = null;
    }

    if (isAuthenticated && user && token) {
      //  FIX: Throttling - solo conectar si pasó suficiente tiempo desde el último intento
      const now = Date.now();
      const timeSinceLastAttempt = now - lastConnectionAttemptRef.current;

      if (timeSinceLastAttempt < CONNECTION_COOLDOWN) {
        // Esperar antes de conectar
        connectionTimeoutRef.current = setTimeout(() => {
          // Store handler cleanup so we can unregister on unmount
          wsHandlerCleanupRef.current = connectWebSocket();
          loadNotifications({ size: 50 }); // Cargar últimas 50
          updateUnreadCount();
          lastConnectionAttemptRef.current = Date.now();
        }, CONNECTION_COOLDOWN - timeSinceLastAttempt);
      } else {
        // Conectar inmediatamente — capture cleanup to unregister handlers on unmount
        wsHandlerCleanupRef.current = connectWebSocket();
        loadNotifications({ size: 50 }); // Cargar últimas 50
        updateUnreadCount();
        lastConnectionAttemptRef.current = Date.now();
      }
    } else {
      disconnectWebSocket();
      setNotifications([]);
      setUnreadCount(0);
    }

    return () => {
      if (connectionTimeoutRef.current) {
        clearTimeout(connectionTimeoutRef.current);
        connectionTimeoutRef.current = null;
      }
      // Unregister WebSocket event handlers to prevent memory leaks
      if (wsHandlerCleanupRef.current) {
        wsHandlerCleanupRef.current();
        wsHandlerCleanupRef.current = null;
      }
      if (isAuthenticated) {
        disconnectWebSocket();
      }
    };
  }, [isAuthenticated, user?.id, token]); //  FIX: Solo user.id en lugar de user completo

  const value = {
    // Estado
    notifications,
    unreadCount,
    isConnected,
    isReconnecting,
    loading,

    // Funciones
    loadNotifications,
    updateUnreadCount,
    markAsRead,
    markAllAsRead,
    deleteNotification,
    connectWebSocket,
    disconnectWebSocket,
  };

  return (
    <NotificationContext.Provider value={value}>
      {children}
    </NotificationContext.Provider>
  );
};

/**
 * Hook para acceder al contexto de notificaciones.
 * 
 * @returns {Object} - Contexto de notificaciones
 */
export const useNotifications = () => {
  const context = useContext(NotificationContext);
  if (!context) {
    //  FIX: Devolver valores por defecto en vez de lanzar error
    // Esto permite que componentes funcionen aunque el provider no esté disponible
    logger.warn('useNotifications: No NotificationProvider found, returning default values');
    return {
      notifications: [],
      unreadCount: 0,
      isConnected: false,
      loading: false,
      loadNotifications: async () => {},
      markAsRead: async () => {},
      markAllAsRead: async () => {},
      deleteNotification: async () => {},
    };
  }
  return context;
};

export default NotificationContext;
