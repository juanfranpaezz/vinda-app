import React, { createContext, useContext, useState, useCallback, useEffect } from 'react';
import {
  getFriends,
  getIncomingFriendRequests,
  getOutgoingFriendRequests,
  getPendingFriendRequestsCount,
} from '../services/api/friendsAPI';
import { useAuth } from './AuthContext';

const FriendsContext = createContext(null);

const noop = () => {};
const emptyArr = [];

const DEFAULT_FRIENDS_CONTEXT = {
  friends: emptyArr,
  incomingRequests: emptyArr,
  outgoingRequests: emptyArr,
  incomingRequestCount: 0,
  loading: false,
  refreshFriends: noop,
};

export const useFriendsContext = () => {
  const ctx = useContext(FriendsContext);
  if (!ctx) {
    throw new Error('useFriendsContext debe usarse dentro de <FriendsProvider>');
  }
  return ctx;
};

export const useFriendsContextOptional = () => {
  const ctx = useContext(FriendsContext);
  return ctx ?? DEFAULT_FRIENDS_CONTEXT;
};

export const FriendsProvider = ({ children }) => {
  const { isAuthenticated } = useAuth();

  const [friends, setFriends] = useState([]);
  const [incomingRequests, setIncomingRequests] = useState([]);
  const [outgoingRequests, setOutgoingRequests] = useState([]);
  const [incomingRequestCount, setIncomingRequestCount] = useState(0);
  const [loading, setLoading] = useState(false);

  const refreshFriends = useCallback(async () => {
    if (!isAuthenticated) return;
    setLoading(true);
    try {
      const [f, inc, out, count] = await Promise.all([
        getFriends(),
        getIncomingFriendRequests(),
        getOutgoingFriendRequests(),
        getPendingFriendRequestsCount(),
      ]);
      setFriends(Array.isArray(f) ? f : []);
      setIncomingRequests(Array.isArray(inc) ? inc : []);
      setOutgoingRequests(Array.isArray(out) ? out : []);
      setIncomingRequestCount(Number(count) || 0);
    } catch {
      // Error silenciado; loading se resetea en finally
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    if (isAuthenticated) {
      refreshFriends();
    } else {
      setFriends([]);
      setIncomingRequests([]);
      setOutgoingRequests([]);
      setIncomingRequestCount(0);
    }
  }, [isAuthenticated, refreshFriends]);

  const value = {
    friends,
    incomingRequests,
    outgoingRequests,
    incomingRequestCount,
    loading,
    refreshFriends,
  };

  return <FriendsContext.Provider value={value}>{children}</FriendsContext.Provider>;
};
