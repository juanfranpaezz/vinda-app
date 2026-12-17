import React from 'react';
import { useLocation } from 'react-router-dom';
import { useAuth } from '../state/AuthContext';
import { ChatSystem } from '../components/ChatSystem';
import './ChatPage.css';

export const ChatPage = ({ branchId = null }) => {
  const { user } = useAuth();
  const location = useLocation();
  const initialRoomId = location.state?.openRoomId;
  
  return (
    <div className="chat-page">
      <div className="chat-container">
        <ChatSystem 
          userRole={user?.role} 
          branchId={branchId}
          initialRoomId={initialRoomId}
        />
      </div>
    </div>
  );
};

export default ChatPage;

