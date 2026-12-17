package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.friend.*;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

public interface FriendshipService {

    List<FriendResponseDTO> listFriends(UserAccount current);

    List<FriendRequestResponseDTO> listIncomingRequests(UserAccount current);

    List<FriendRequestResponseDTO> listOutgoingRequests(UserAccount current);

    long countIncomingRequests(UserAccount current);

    void sendFriendRequest(UserAccount current, FriendRequestDTO dto);

    void acceptFriendRequest(UserAccount current, Long friendshipId, AcceptFriendRequestDTO dto);

    void rejectFriendRequest(UserAccount current, Long friendshipId);

    void removeFriendship(UserAccount current, Long friendshipId);

    void blockUser(UserAccount current, Long friendshipId);

    void updateMyPrivacy(UserAccount current, Long friendshipId, UpdateFriendPrivacyDTO dto);

    List<FriendSearchResultDTO> searchUsers(UserAccount current, String query);

    FriendInviteLinkDTO generateInviteLink(UserAccount current);

    FriendInviteResolveDTO resolveInviteToken(String token);

    void acceptInviteToken(UserAccount current, String token);
}
