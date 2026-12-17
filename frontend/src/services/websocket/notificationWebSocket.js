import SockJS from 'sockjs-client';
import { Client } from '@stomp/stompjs';
import logger from '../../utils/logger';

/**
 * Cliente WebSocket para notificaciones en tiempo real.
 * 
 * Arquitectura:
 * - Usa SockJS para compatibilidad con navegadores sin WebSocket nativo
 * - Usa STOMP sobre WebSocket para comunicación estructurada
 * - Reconexión automática con backoff exponencial
 * - Heartbeat para mantener conexión activa
 * 
 * Aplica Singleton Pattern - una sola instancia de conexión WebSocket.
 * Aplica Observer Pattern - clientes se suscriben y reciben callbacks.
 */

// SockJS requires http:// or https:// (NOT wss:// or ws://)
// If VITE_WS_URL is set with wss://, convert to https:// automatically
const _rawWsUrl = import.meta.env.VITE_WS_URL || 'http://localhost:8080/ws';
const WS_URL = _rawWsUrl.replace(/^wss:\/\//, 'https://').replace(/^ws:\/\//, 'http://');
const RECONNECT_DELAY = parseInt(import.meta.env.VITE_WS_RECONNECT_DELAY || '3000', 10);
const MAX_RECONNECT_ATTEMPTS = parseInt(import.meta.env.VITE_WS_MAX_RECONNECT_ATTEMPTS || '5', 10);

class NotificationWebSocket {
  constructor() {
    this.client = null;
    this.connected = false;
    this.reconnectAttempts = 0;
    this.subscriptions = new Map();
    this.messageHandlers = [];
    this.connectionHandlers = [];
    this.disconnectionHandlers = [];
    this.token = null;
    this.userId = null;
    this.rateLimited = false; //  FIX: Flag para detener reintentos cuando hay 429
    this.rateLimitCooldown = null; //  FIX: Timeout para el cooldown
  }

  /**
   * Conecta al servidor WebSocket.
   * 
   * @param {string} jwtToken - Token JWT para autenticación
   * @param {number} userId - ID del usuario autenticado
   */
  connect(jwtToken, userId) {
    if (this.connected) {
      logger.warn('WebSocket already connected');
      return;
    }

    this.token = jwtToken;
    this.userId = userId;

    logger.info('Connecting to WebSocket...', { url: WS_URL, userId });

    // Crear cliente STOMP
    this.client = new Client({
      webSocketFactory: () => new SockJS(WS_URL),
      
      // Headers de conexión con JWT
      connectHeaders: {
        Authorization: `Bearer ${jwtToken}`,
      },

      // Configuración de heartbeat (ping/pong)
      heartbeatIncoming: 10000, // Esperar heartbeat del servidor cada 10s
      heartbeatOutgoing: 10000, // Enviar heartbeat al servidor cada 10s

      //  FIX: Callback de conexión exitosa - resetear rate limit
      onConnect: () => {
        this.connected = true;
        this.reconnectAttempts = 0;
        this.rateLimited = false; //  FIX: Resetear flag de rate limit al conectar
        if (this.rateLimitCooldown) {
          clearTimeout(this.rateLimitCooldown);
          this.rateLimitCooldown = null;
        }
        logger.info('WebSocket connected successfully', { userId });

        // Suscribirse al topic personal del usuario
        this.subscribeToPersonalNotifications();

        // Notificar a los handlers de conexión
        this.connectionHandlers.forEach(handler => handler());
      },

      // Callback de desconexión
      onDisconnect: () => {
        this.connected = false;
        logger.warn('WebSocket disconnected', { userId });

        // Notificar a los handlers de desconexión
        this.disconnectionHandlers.forEach(handler => handler());
      },

      onWebSocketError: (error) => {
        logger.error('WebSocket error', error);
        if (error && (error.status === 429 || error.statusCode === 429 ||
            (error.message && error.message.includes('429')))) {
          this._handleRateLimit('WebSocket error 429');
        }
      },

      onStompError: (frame) => {
        logger.error('STOMP error', { command: frame.command, headers: frame.headers, body: frame.body });
        let errorBody = {};
        try { errorBody = frame.body ? JSON.parse(frame.body) : {}; } catch { /* ignore */ }
        if (errorBody.status === 429 || errorBody.statusCode === 429 ||
            (frame.headers && frame.headers['status-code'] === '429')) {
          this._handleRateLimit('STOMP error 429');
        }
      },

      //  FIX: Reconexión automática con backoff exponencial
      reconnectDelay: () => {
        //  FIX: Backoff exponencial para evitar spam al servidor
        const delay = Math.min(
          RECONNECT_DELAY * Math.pow(2, this.reconnectAttempts - 1),
          30000 // Máximo 30 segundos
        );
        return delay;
      },
      
      //  FIX: Callback antes de reconectar con manejo de rate limiting
      beforeConnect: () => {
        //  FIX: Si estamos en rate limit, no intentar reconectar
        if (this.rateLimited) {
          logger.warn('Rate limited, skipping reconnection attempt');
          return false;
        }
        
        //  FIX: Si recibimos 429, no intentar reconectar
        if (this.reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
          logger.error('Max reconnection attempts reached', {
            attempts: this.reconnectAttempts,
          });
          this.disconnect();
          return false;
        }
        
        this.reconnectAttempts++;
        
        logger.info('Attempting to reconnect...', {
          attempt: this.reconnectAttempts,
          maxAttempts: MAX_RECONNECT_ATTEMPTS,
        });
        
        return true;
      },
    });

    // Activar cliente
    this.client.activate();
  }

  /**
   * Suscribe al topic personal de notificaciones del usuario.
   * Topic: /queue/notifications/{userId}
   */
  subscribeToPersonalNotifications() {
    if (!this.client || !this.userId) {
      logger.error('Cannot subscribe: client or userId not set');
      return;
    }

    const destination = `/queue/notifications/${this.userId}`;

    const subscription = this.client.subscribe(destination, (message) => {
      try {
        const notification = JSON.parse(message.body);
        logger.info('Notification received', { notificationId: notification.id });

        // Enviar ACK al servidor
        this.sendAck(notification.id);

        // Notificar a todos los handlers registrados
        this.messageHandlers.forEach(handler => {
          try {
            handler(notification);
          } catch (error) {
            logger.error('Error in message handler', error);
          }
        });
      } catch (error) {
        logger.error('Error processing notification', error);
      }
    });

    this.subscriptions.set('personal', subscription);
    logger.info('Subscribed to personal notifications', { destination });
  }

  /**
   * Envía ACK de recepción de notificación al servidor.
   * 
   * @param {number} notificationId - ID de la notificación
   */
  sendAck(notificationId) {
    if (!this.client || !this.connected) {
      logger.warn('Cannot send ACK: not connected');
      return;
    }

    try {
      this.client.publish({
        destination: '/app/notifications/ack',
        body: JSON.stringify(notificationId),
      });
      logger.debug('ACK sent for notification', { notificationId });
    } catch (error) {
      logger.error('Error sending ACK', error);
    }
  }

  /**
   * Publica un mensaje a un destino STOMP arbitrario.
   *
   * @param {string} destination - Destino STOMP (ej. /app/chat/1/typing)
   * @param {object|string} body - Payload (se serializa a JSON si es objeto)
   */
  publish(destination, body) {
    if (!this.client || !this.connected) {
      logger.warn('[WS] Cannot publish: not connected', { destination });
      return;
    }
    try {
      this.client.publish({
        destination,
        body: typeof body === 'string' ? body : JSON.stringify(body),
      });
    } catch (error) {
      logger.error('[WS] Error publishing', { destination, error });
    }
  }

  /**
   * Registra un handler para recibir notificaciones.
   * 
   * @param {function} handler - Función callback que recibe la notificación
   * @returns {function} - Función para desregistrar el handler
   */
  onMessage(handler) {
    this.messageHandlers.push(handler);
    
    // Retornar función de cleanup
    return () => {
      const index = this.messageHandlers.indexOf(handler);
      if (index > -1) {
        this.messageHandlers.splice(index, 1);
      }
    };
  }

  /**
   * Registra un handler para evento de conexión.
   * 
   * @param {function} handler - Función callback
   * @returns {function} - Función para desregistrar el handler
   */
  onConnect(handler) {
    this.connectionHandlers.push(handler);
    
    // Si ya está conectado, ejecutar inmediatamente
    if (this.connected) {
      handler();
    }
    
    return () => {
      const index = this.connectionHandlers.indexOf(handler);
      if (index > -1) {
        this.connectionHandlers.splice(index, 1);
      }
    };
  }

  /**
   * Registra un handler para evento de desconexión.
   * 
   * @param {function} handler - Función callback
   * @returns {function} - Función para desregistrar el handler
   */
  onDisconnect(handler) {
    this.disconnectionHandlers.push(handler);
    
    return () => {
      const index = this.disconnectionHandlers.indexOf(handler);
      if (index > -1) {
        this.disconnectionHandlers.splice(index, 1);
      }
    };
  }

  /**
   * Activa el modo rate-limit: detiene reintentos por 60 segundos.
   * Extraído para evitar duplicación entre onWebSocketError y onStompError.
   */
  _handleRateLimit(source) {
    logger.warn(`Rate limit (429) detected [${source}], pausing reconnection for 60s`);
    this.rateLimited = true;
    this.reconnectAttempts = MAX_RECONNECT_ATTEMPTS;
    if (this.rateLimitCooldown) clearTimeout(this.rateLimitCooldown);
    this.rateLimitCooldown = setTimeout(() => {
      this.rateLimited = false;
      this.reconnectAttempts = 0;
      this.rateLimitCooldown = null;
      logger.info('Resuming WebSocket reconnection after rate-limit cooldown');
    }, 60000);
  }

  /**
   * Desconecta del servidor WebSocket.
   */
  disconnect() {
    if (!this.client) {
      return;
    }

    logger.info('Disconnecting from WebSocket...', { userId: this.userId });

    // Desuscribirse de todos los topics
    this.subscriptions.forEach((subscription, key) => {
      try {
        subscription.unsubscribe();
        logger.debug('Unsubscribed from', { key });
      } catch (error) {
        logger.error('Error unsubscribing', { key, error });
      }
    });
    this.subscriptions.clear();

    // Desactivar cliente
    try {
      this.client.deactivate();
    } catch (error) {
      logger.error('Error deactivating client', error);
    }

    this.client = null;
    this.connected = false;
    this.token = null;
    this.userId = null;
    this.reconnectAttempts = 0;

    logger.info('WebSocket disconnected');
  }

  /**
   * Verifica si está conectado.
   * 
   * @returns {boolean}
   */
  isConnected() {
    return this.connected;
  }

  /**
   * Suscribe a un topic STOMP arbitrario.
   * Útil para el sistema de chat (topics /queue/chat/{roomId}).
   *
   * @param {string} destination - Topic STOMP
   * @param {function} callback - Handler del mensaje
   * @returns {object|null} Suscripción STOMP (con .unsubscribe()) o null si no conectado
   */
  subscribeToTopic(destination, callback) {
    if (!this.client || !this.connected) {
      logger.warn('[WS] Cannot subscribe to topic: not connected', { destination });
      return null;
    }
    try {
      return this.client.subscribe(destination, (frame) => {
        try { callback(frame); } catch (e) { logger.error('[WS] Error en callback', e); }
      });
    } catch (e) {
      logger.error('[WS] Error suscribiendo a topic', { destination, e });
      return null;
    }
  }
}

// Exportar instancia singleton
export const notificationWebSocket = new NotificationWebSocket();

export default notificationWebSocket;
