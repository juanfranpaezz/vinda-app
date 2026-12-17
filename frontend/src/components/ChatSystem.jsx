import React, { useState, useEffect, useRef, useCallback } from 'react';
import {
  getClientChatRooms,
  getBranchChatRooms,
  getCompanyChatRooms,
  sendMessage,
  getChatMessages,
  markMessagesAsRead,
  searchChatRoomsByClient,
  getChatRoomStatus,
  deleteMessage as deleteMessageAPI
} from '../services/api/chatAPI';
import notificationWebSocket from '../services/websocket/notificationWebSocket';
import { showToast } from '../utils/showToast';
import { useAuth } from '../state/AuthContext';
import LoadingSpinner, { LoadingSpinnerBlock } from './ui/LoadingSpinner';
import './ChatSystem.css';

/**
 * Sistema de chat Cliente ↔ Sucursal.
 * - Profesionales NO aparecen en el chat para proteger su privacidad.
 * - Mensajes en tiempo real via WebSocket (fallback: polling cada 8 s).
 * - isOwnMessage calculado en frontend comparando senderId con currentUser.id.
 * - URL de búsqueda FIXED: /chat/rooms/search?branchId=X&name=Y.
 */
export const ChatSystem = ({ userRole, branchId = null, initialRoomId = null }) => {
  const { user } = useAuth();
  const currentUserId = user?.id;

  const [chatRooms, setChatRooms]     = useState([]);
  const [selectedRoom, setSelectedRoom] = useState(null);
  const [messages, setMessages]       = useState([]);
  const [newMessage, setNewMessage]   = useState('');
  const [loading, setLoading]         = useState(true);
  const [sending, setSending]         = useState(false);
  const [searchTerm, setSearchTerm]   = useState('');
  const messagesEndRef  = useRef(null);
  const pollingRef      = useRef(null);
  const wsSubscription  = useRef(null);
  const typingSubscription = useRef(null);
  const selectedRoomRef = useRef(null);

  const [typingUserName, setTypingUserName] = useState(null);
  const [typingUserId, setTypingUserId]     = useState(null);
  const typingTimeoutRef  = useRef(null);
  const lastTypingSentRef = useRef(0);

  const isOwnerOrSupervisor = userRole === 'OWNER' || userRole === 'SUPERVISOR';
  const isStaff = isOwnerOrSupervisor || userRole === 'PROFESSIONAL';
  const [chatStatus, setChatStatus] = useState(null);
  const [menuMessageId, setMenuMessageId] = useState(null);

  // Vista "Todas las sucursales": filtro client-side por nombre/sucursal
  const displayedRooms = !isStaff || branchId
    ? chatRooms
    : searchTerm.trim()
      ? chatRooms.filter(
          (r) =>
            (r.clientName || '').toLowerCase().includes(searchTerm.toLowerCase()) ||
            (r.branchName || '').toLowerCase().includes(searchTerm.toLowerCase())
        )
      : chatRooms;

  const TYPING_DEBOUNCE_MS = 3000;
  const TYPING_DISPLAY_MS  = 3500;

  const emitTyping = useCallback(() => {
    if (!selectedRoomRef.current || !currentUserId) return;
    const now = Date.now();
    if (now - lastTypingSentRef.current < TYPING_DEBOUNCE_MS) return;
    lastTypingSentRef.current = now;

    notificationWebSocket.publish(
      `/app/chat/${selectedRoomRef.current.id}/typing`,
      { userId: currentUserId, userName: user?.fullName || user?.name || '' }
    );
  }, [currentUserId, user]);

  const handleInputChange = useCallback((e) => {
    setNewMessage(e.target.value);
    emitTyping();
  }, [emitTyping]);

  // ── Helpers ──────────────────────────────────────────────────────────────────

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  };

  const getUnreadCount = (room) =>
    isStaff ? room.unreadByBranch : room.unreadByClient;

  const formatTime = (dateString) => {
    if (!dateString) return '';
    const date = new Date(dateString);
    const now   = new Date();
    const diffDays = Math.floor((now - date) / (1000 * 60 * 60 * 24));
    if (diffDays === 0) {
      return date.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
    } else if (diffDays === 1) {
      return 'Ayer ' + date.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
    } else {
      return date.toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
    }
  };

  // ── Carga de salas ────────────────────────────────────────────────────────────

  const loadChatRooms = useCallback(async () => {
    try {
      setLoading(true);
      let rooms;
      if (isStaff && branchId) {
        rooms = await getBranchChatRooms(branchId);
      } else if (isStaff && !branchId) {
        rooms = await getCompanyChatRooms();
      } else {
        rooms = await getClientChatRooms();
      }
      setChatRooms(Array.isArray(rooms) ? rooms : []);
    } catch {
      showToast('Error al cargar conversaciones', 'error');
    } finally {
      setLoading(false);
    }
  }, [isStaff, branchId]);

  useEffect(() => { loadChatRooms(); }, [loadChatRooms]);

  // Auto-seleccionar sala cuando se navega con openRoomId (ej. desde botón Contactar)
  useEffect(() => {
    if (initialRoomId && chatRooms.length > 0 && !selectedRoom) {
      const room = chatRooms.find((r) => r.id === initialRoomId || r.id === Number(initialRoomId));
      if (room) {
        setSelectedRoom(room);
        getChatRoomStatus(room.id).then(setChatStatus).catch(() => setChatStatus(null));
      }
    }
  }, [initialRoomId, chatRooms, selectedRoom]);

  // ── Carga de mensajes (con paginación: últimos 50 + "cargar más") ────────────

  const PAGE_SIZE = 50;
  const lastMessageCountRef = useRef(0);
  const [hasMore, setHasMore] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);

  const loadMessages = useCallback(async (roomId) => {
    if (!roomId) return;
    try {
      const data = await getChatMessages(roomId, { limit: PAGE_SIZE, offset: 0 });
      const sorted = Array.isArray(data) ? [...data].sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt)) : [];
      setMessages(sorted);
      setHasMore(data.length >= PAGE_SIZE);
      if (sorted.length !== lastMessageCountRef.current) {
        lastMessageCountRef.current = sorted.length;
        await markMessagesAsRead(roomId).catch(() => {});
        setChatRooms(prev => prev.map(r => {
          if (r.id !== roomId) return r;
          return isStaff
            ? { ...r, unreadByBranch: 0 }
            : { ...r, unreadByClient: 0 };
        }));
      }
    } catch (err) {
      if (err?.status >= 400 && err?.status < 500) {
        showToast('No se pudo cargar la conversación', 'error');
      }
    }
  }, [isStaff]);

  const loadOlderMessages = useCallback(async () => {
    if (!selectedRoom || loadingMore || !hasMore) return;
    setLoadingMore(true);
    try {
      const older = await getChatMessages(selectedRoom.id, { limit: PAGE_SIZE, offset: messages.length });
      if (!Array.isArray(older) || older.length === 0) {
        setHasMore(false);
      } else {
        const sorted = [...older].sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt));
        setMessages(prev => [...sorted, ...prev]);
        setHasMore(older.length >= PAGE_SIZE);
      }
    } catch { /* silencioso */ }
    setLoadingMore(false);
  }, [selectedRoom, messages.length, loadingMore, hasMore]);

  // ── WebSocket + polling fallback ──────────────────────────────────────────────

  // Fix #13: limpia la sala seleccionada cuando cambia la sucursal (modo owner)
  const prevBranchIdRef = useRef(branchId);
  useEffect(() => {
    if (prevBranchIdRef.current !== branchId) {
      prevBranchIdRef.current = branchId;
      setSelectedRoom(null);
      setMessages([]);
      lastMessageCountRef.current = 0;
    }
  }, [branchId]);

  const subscribeToRoomTopic = useCallback((roomId) => {
    const topic = `/topic/chat/${roomId}`;
    const sub = notificationWebSocket.subscribeToTopic(topic, (frame) => {
      try {
        const msg = JSON.parse(frame.body);
        setMessages(prev => {
          if (prev.some(m => m.id === msg.id)) return prev;
          lastMessageCountRef.current = prev.length + 1;
          return [...prev, msg];
        });
        if (selectedRoomRef.current?.id === msg.chatRoomId) {
          markMessagesAsRead(msg.chatRoomId).catch(() => {});
          setChatRooms(prev => prev.map(r => {
            if (r.id !== msg.chatRoomId) return r;
            return isStaff
              ? { ...r, unreadByBranch: 0 }
              : { ...r, unreadByClient: 0 };
          }));
        }
      } catch { /* mensajes malformados */ }
    });
    return sub;
  }, [isStaff]);

  const subscribeToTypingTopic = useCallback((roomId) => {
    const topic = `/topic/chat/${roomId}/typing`;
    return notificationWebSocket.subscribeToTopic(topic, (frame) => {
      try {
        const data = JSON.parse(frame.body);
        if (data.userId === currentUserId) return;

        setTypingUserName(data.userName || 'Alguien');
        setTypingUserId(data.userId);

        if (typingTimeoutRef.current) clearTimeout(typingTimeoutRef.current);
        typingTimeoutRef.current = setTimeout(() => {
          setTypingUserName(null);
          setTypingUserId(null);
        }, TYPING_DISPLAY_MS);
      } catch { /* ignore malformed */ }
    });
  }, [currentUserId]);

  useEffect(() => {
    selectedRoomRef.current = selectedRoom;
    if (!selectedRoom) return;

    lastMessageCountRef.current = 0;
    setTypingUserName(null);
    setTypingUserId(null);
    loadMessages(selectedRoom.id);

    wsSubscription.current = subscribeToRoomTopic(selectedRoom.id);
    typingSubscription.current = subscribeToTypingTopic(selectedRoom.id);
    let subscribed = !!wsSubscription.current;

    let cleanupOnConnect = null;
    if (!subscribed) {
      cleanupOnConnect = notificationWebSocket.onConnect(() => {
        if (!wsSubscription.current) {
          wsSubscription.current = subscribeToRoomTopic(selectedRoomRef.current?.id);
          typingSubscription.current = subscribeToTypingTopic(selectedRoomRef.current?.id);
          if (wsSubscription.current) {
            clearInterval(pollingRef.current);
            pollingRef.current = null;
          }
        }
      });
      pollingRef.current = setInterval(() => {
        loadMessages(selectedRoomRef.current?.id);
      }, 8000);
    }

    return () => {
      if (wsSubscription.current) {
        try { wsSubscription.current.unsubscribe(); } catch { /* ignore */ }
        wsSubscription.current = null;
      }
      if (typingSubscription.current) {
        try { typingSubscription.current.unsubscribe(); } catch { /* ignore */ }
        typingSubscription.current = null;
      }
      if (pollingRef.current) {
        clearInterval(pollingRef.current);
        pollingRef.current = null;
      }
      if (typingTimeoutRef.current) {
        clearTimeout(typingTimeoutRef.current);
        typingTimeoutRef.current = null;
      }
      if (cleanupOnConnect) cleanupOnConnect();
    };
  }, [selectedRoom?.id, loadMessages, subscribeToRoomTopic, subscribeToTypingTopic]);

  useEffect(() => { scrollToBottom(); }, [messages]);

  // ── Acciones ──────────────────────────────────────────────────────────────────

  const handleSearch = async (term) => {
    setSearchTerm(term);
    if (!isStaff) return;
    if (!term.trim()) { loadChatRooms(); return; }
    // Búsqueda por sucursal: usa API. Vista "Todas": no hay endpoint, se oculta el buscador
    if (!branchId) return;
    try {
      const rooms = await searchChatRoomsByClient(branchId, term);
      setChatRooms(rooms);
    } catch { /* silencioso */ }
  };

  const handleSelectRoom = async (room) => {
    setSelectedRoom(room);
    try {
      const status = await getChatRoomStatus(room.id);
      setChatStatus(status);
    } catch { setChatStatus(null); }
  };

  const handleSendMessage = async (e) => {
    e.preventDefault();
    if (!newMessage.trim() || !selectedRoom) return;
    setSending(true);
    try {
      const sent = await sendMessage(selectedRoom.id, newMessage.trim());
      setNewMessage('');
      // Optimistic update: agregar el mensaje enviado inmediatamente
      setMessages(prev => {
        if (prev.some(m => m.id === sent.id)) return prev;
        return [...prev, sent];
      });
    } catch {
      showToast('Error al enviar mensaje', 'error');
    } finally {
      setSending(false);
    }
  };

  const handleDeleteMessage = async (messageId) => {
    if (!selectedRoom) return;
    try {
      const updated = await deleteMessageAPI(selectedRoom.id, messageId);
      setMessages(prev => prev.map(m => m.id === messageId
        ? { ...m, messageText: updated?.messageText ?? 'Mensaje eliminado', deleted: true }
        : m
      ));
    } catch {
      showToast('Error al eliminar mensaje', 'error');
    }
    setMenuMessageId(null);
  };

  // Close menu on outside click
  useEffect(() => {
    if (menuMessageId === null) return;
    const close = () => setMenuMessageId(null);
    document.addEventListener('click', close);
    return () => document.removeEventListener('click', close);
  }, [menuMessageId]);

  // ── Render ────────────────────────────────────────────────────────────────────

  if (loading) {
    return (
      <div className="chat-system">
        <div className="chat-loading-center">
          <LoadingSpinnerBlock minHeight="240px" />
        </div>
      </div>
    );
  }

  return (
    <div className="chat-system">
      {/* Sidebar */}
      <div className="chat-sidebar">
        <div className="sidebar-header">
          <h3>Conversaciones</h3>
        </div>

        {isStaff && branchId && (
          <div className="sidebar-search">
            <input
              type="text"
              placeholder="Buscar por nombre…"
              value={searchTerm}
              onChange={(e) => handleSearch(e.target.value)}
            />
          </div>
        )}
        {isStaff && !branchId && (
          <div className="sidebar-search">
            <input
              type="text"
              placeholder="Buscar por nombre o sucursal…"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
            />
          </div>
        )}

        <div className="chat-rooms-list">
          {displayedRooms.length === 0 ? (
              <div className="empty-chats">
              <div className="empty-chats__icon"></div>
              <p className="empty-chats__text">
                {isStaff
                  ? searchTerm.trim()
                    ? 'No hay conversaciones que coincidan con la búsqueda'
                    : 'Ningún cliente ha iniciado una conversación aún'
                  : 'No tenés conversaciones abiertas todavía'}
              </p>
            </div>
          ) : (
            displayedRooms.map(room => {
              const unread = getUnreadCount(room);
              return (
                <div
                  key={room.id}
                  className={`chat-room-item ${selectedRoom?.id === room.id ? 'active' : ''}`}
                  onClick={() => handleSelectRoom(room)}
                >
                  <div className="room-avatar">
                    {isStaff
                      ? room.clientName?.[0]?.toUpperCase() || 'C'
                      : room.branchName?.[0]?.toUpperCase() || 'S'}
                  </div>
                  <div className="room-info">
                    <div className="room-header">
                      <span className="room-name">
                        {isStaff ? room.clientName : room.branchName}
                      </span>
                      {room.lastMessageAt && (
                        <span className="room-time">{formatTime(room.lastMessageAt)}</span>
                      )}
                    </div>
                    {isStaff && !branchId && room.branchName && (
                      <span className="room-branch-hint">
                        {room.branchName}
                      </span>
                    )}
                    <div className="room-preview">
                      <span className="preview-text">
                        {room.lastMessagePreview || 'Sin mensajes'}
                      </span>
                      {unread > 0 && (
                        <span className="unread-badge">{unread}</span>
                      )}
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>
      </div>

      {/* Panel principal */}
      <div className="chat-main">
        {selectedRoom ? (
          <>
            <div className="chat-header">
              <div className="header-info">
                <div className="header-avatar">
                  {isStaff
                    ? selectedRoom.clientName?.[0]?.toUpperCase() || 'C'
                    : selectedRoom.branchName?.[0]?.toUpperCase() || 'S'}
                </div>
                <div>
                  <h4>{isStaff ? selectedRoom.clientName : selectedRoom.branchName}</h4>
                  {isStaff && selectedRoom.clientEmail && (
                    <p className="header-subtitle">{selectedRoom.clientEmail}</p>
                  )}
                  {isStaff && !branchId && selectedRoom.branchName && (
                    <p className="header-subtitle chat-header-branch">
                      {selectedRoom.branchName}
                    </p>
                  )}
                </div>
              </div>
            </div>

            {typingUserName && typingUserId !== currentUserId && (
              <div className="chat-typing-indicator">
                {typingUserName} está escribiendo…
              </div>
            )}

            <div className="chat-messages">
              {hasMore && (
                <div className="chat-load-older">
                  <button
                    type="button"
                    onClick={loadOlderMessages}
                    disabled={loadingMore}
                    aria-busy={loadingMore}
                    aria-label={loadingMore ? 'Obteniendo mensajes anteriores' : 'Cargar mensajes anteriores'}
                    className="chat-load-older__btn"
                  >
                    {loadingMore ? (
                      <span className="chat-load-older__spinner">
                        <LoadingSpinner size="sm" />
                      </span>
                    ) : (
                      'Cargar mensajes anteriores'
                    )}
                  </button>
                </div>
              )}
              {messages.length === 0 ? (
                <div className="empty-messages">
                  <div className="empty-messages__icon"></div>
                  <p>No hay mensajes aún</p>
                  <p className="subtitle">Sé el primero en escribir</p>
                </div>
              ) : (
                messages.map((message) => {
                  const isOwnMessage = message.senderId === currentUserId;
                  const isDeleted = message.deleted;

                  return (
                    <div
                      key={message.id}
                      className={`message ${isOwnMessage ? 'own' : 'other'}`}
                    >
                      <div className="message-bubble" style={isDeleted ? { opacity: 0.6 } : undefined}>
                        {!isOwnMessage && (
                          <div className="message-sender">{message.senderName}</div>
                        )}
                        {isDeleted ? (
                          <div className="message-text message-text--deleted">
                            Mensaje eliminado
                          </div>
                        ) : (
                          <div className="message-text">{message.messageText}</div>
                        )}
                        <div className="message-time">
                          {formatTime(message.createdAt)}
                          {isOwnMessage && !isDeleted && (
                            <span className="read-indicator">
                              {message.isRead ? ' ' : ' '}
                            </span>
                          )}
                        </div>
                      </div>

                      {isStaff && !isDeleted && (
                        <div className="chat-msg-menu" style={{ alignSelf: isOwnMessage ? 'flex-end' : 'flex-start' }}>
                          <button
                            onClick={(e) => { e.stopPropagation(); setMenuMessageId(menuMessageId === message.id ? null : message.id); }}
                            className="chat-msg-menu__trigger"
                            title="Opciones"
                          >⋮</button>
                          {menuMessageId === message.id && (
                            <div
                              onClick={(e) => e.stopPropagation()}
                              style={{
                                position: 'absolute', bottom: '100%',
                                [isOwnMessage ? 'right' : 'left']: 0,
                                background: '#fff', border: '1px solid #e5e7eb',
                                borderRadius: '6px', boxShadow: '0 2px 8px rgba(0,0,0,0.12)',
                                zIndex: 10, minWidth: '140px',
                              }}
                            >
                              <button
                                onClick={() => handleDeleteMessage(message.id)}
                                style={{
                                  display: 'block', width: '100%', padding: '8px 12px',
                                  background: 'none', border: 'none', cursor: 'pointer',
                                  fontSize: '13px', color: '#ef4444', textAlign: 'left',
                                }}
                              >
                                Eliminar mensaje
                              </button>
                            </div>
                          )}
                        </div>
                      )}
                    </div>
                  );
                })
              )}
              <div ref={messagesEndRef} />
            </div>

            {chatStatus?.businessHoursOnly && !chatStatus?.withinBusinessHours && !isStaff && (
              <div className="chat-biz-hours">
                Fuera del horario de atención
                {chatStatus.businessHoursStart && chatStatus.businessHoursEnd && (
                  <span> ({chatStatus.businessHoursStart} – {chatStatus.businessHoursEnd})</span>
                )}
                . Tu mensaje será respondido en el próximo horario hábil.
              </div>
            )}
            <form className="chat-input" onSubmit={handleSendMessage}>
              <input
                type="text"
                placeholder="Escribí un mensaje…"
                value={newMessage}
                onChange={handleInputChange}
                disabled={sending}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    handleSendMessage(e);
                  }
                }}
              />
              <button
                type="submit"
                disabled={sending || !newMessage.trim()}
                style={{
                  padding: '10px 18px', background: sending || !newMessage.trim() ? '#d1d5db' : '#111',
                  color: '#fff', border: 'none', borderRadius: '8px',
                  cursor: sending || !newMessage.trim() ? 'not-allowed' : 'pointer',
                  fontWeight: 600, fontSize: '16px',
                }}
              >
                {sending ? '…' : ''}
              </button>
            </form>
          </>
        ) : (
          <div className="no-chat-selected">
            <div className="placeholder-icon"></div>
            <h3>Seleccioná una conversación</h3>
            <p>Elegí una conversación de la lista para empezar a chatear</p>
          </div>
        )}
      </div>
    </div>
  );
};

export default ChatSystem;
