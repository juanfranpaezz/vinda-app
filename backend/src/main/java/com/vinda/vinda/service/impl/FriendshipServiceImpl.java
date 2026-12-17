package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.friend.*;
import com.vinda.vinda.model.entity.FriendInviteToken;
import com.vinda.vinda.model.entity.Friendship;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FriendshipPrivacyLevel;
import com.vinda.vinda.model.enums.FriendshipStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.FriendInviteTokenRepository;
import com.vinda.vinda.repository.FriendshipRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.FriendshipService;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FriendshipServiceImpl implements FriendshipService {

    private static final int REJECT_COOLDOWN_DAYS = 30;
    private static final int MAX_FRIEND_REQUESTS_PER_DAY = 20;
    private static final int MAX_INVITE_LINKS_PER_DAY = 10;
    private static final int INVITE_EXPIRY_DAYS = 7;
    private static final int SEARCH_MIN_LENGTH = 2;
    private static final int SEARCH_MAX_RESULTS = 20;

    private final FriendshipRepository friendshipRepository;
    private final FriendInviteTokenRepository friendInviteTokenRepository;
    private final UserAccountRepository userAccountRepository;
    private final RealTimeNotificationService realTimeNotificationService;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    @Override
    @Transactional(readOnly = true)
    public List<FriendResponseDTO> listFriends(UserAccount current) {
        return friendshipRepository.findByUserInvolvedAndStatus(current.getId(), FriendshipStatus.ACCEPTED).stream()
                .map(f -> toFriendResponse(f, current))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<FriendRequestResponseDTO> listIncomingRequests(UserAccount current) {
        return friendshipRepository.findIncomingPending(current.getId(), FriendshipStatus.PENDING).stream()
                .map(f -> toRequestResponse(f, current, "INCOMING"))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<FriendRequestResponseDTO> listOutgoingRequests(UserAccount current) {
        return friendshipRepository.findOutgoingPending(current.getId(), FriendshipStatus.PENDING).stream()
                .map(f -> toRequestResponse(f, current, "OUTGOING"))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public long countIncomingRequests(UserAccount current) {
        return friendshipRepository.countIncomingPending(current.getId(), FriendshipStatus.PENDING);
    }

    @Override
    @Transactional
    public void sendFriendRequest(UserAccount current, FriendRequestDTO dto) {
        UserAccount target = resolveTargetUser(current, dto);
        assertCanInteract(current, target);
        checkDailyFriendRequestLimit(current);
        applyFriendRequestTransition(current, target);
    }

    @Override
    @Transactional
    public void acceptFriendRequest(UserAccount current, Long friendshipId, AcceptFriendRequestDTO dto) {
        Friendship f = loadFriendshipParticipant(friendshipId, current);
        if (f.getStatus() != FriendshipStatus.PENDING) {
            throw new BadRequestException("La solicitud no está pendiente.");
        }
        if (f.getRequestedBy().getId().equals(current.getId())) {
            throw new BadRequestException("No podés aceptar tu propia solicitud.");
        }
        FriendshipPrivacyLevel mine = dto != null && dto.getPrivacyLevel() != null
                ? dto.getPrivacyLevel()
                : FriendshipPrivacyLevel.FREE_BUSY;
        if (f.getUserA().getId().equals(current.getId())) {
            f.setPrivacyLevelA(mine);
            f.setPrivacyLevelB(FriendshipPrivacyLevel.FREE_BUSY);
        } else {
            f.setPrivacyLevelB(mine);
            f.setPrivacyLevelA(FriendshipPrivacyLevel.FREE_BUSY);
        }
        f.setStatus(FriendshipStatus.ACCEPTED);
        f.setAcceptedAt(TimezoneUtils.nowDateTimeFallback());
        f.setRejectedAt(null);
        f.setBlockedByUserId(null);
        friendshipRepository.save(f);

        UserAccount requester = f.getRequestedBy();
        notifyFriendRequestAccepted(requester, current, f);
    }

    @Override
    @Transactional
    public void rejectFriendRequest(UserAccount current, Long friendshipId) {
        Friendship f = loadFriendshipParticipant(friendshipId, current);
        if (f.getStatus() != FriendshipStatus.PENDING) {
            throw new BadRequestException("La solicitud no está pendiente.");
        }
        if (f.getRequestedBy().getId().equals(current.getId())) {
            throw new BadRequestException("No podés rechazar una solicitud que vos enviaste.");
        }
        f.setStatus(FriendshipStatus.REJECTED);
        f.setRejectedAt(TimezoneUtils.nowDateTimeFallback());
        friendshipRepository.save(f);
    }

    @Override
    @Transactional
    public void removeFriendship(UserAccount current, Long friendshipId) {
        Friendship f = loadFriendshipParticipant(friendshipId, current);
        if (f.getStatus() != FriendshipStatus.ACCEPTED && f.getStatus() != FriendshipStatus.BLOCKED) {
            throw new BadRequestException("Solo podés eliminar una amistad activa o un bloqueo.");
        }
        f.setStatus(FriendshipStatus.REMOVED);
        f.setBlockedByUserId(null);
        friendshipRepository.save(f);
    }

    @Override
    @Transactional
    public void blockUser(UserAccount current, Long friendshipId) {
        Friendship f = loadFriendshipParticipant(friendshipId, current);
        if (f.getStatus() != FriendshipStatus.ACCEPTED) {
            throw new BadRequestException("Solo podés bloquear desde una amistad aceptada.");
        }
        f.setStatus(FriendshipStatus.BLOCKED);
        f.setBlockedByUserId(current.getId());
        friendshipRepository.save(f);
    }

    @Override
    @Transactional
    public void updateMyPrivacy(UserAccount current, Long friendshipId, UpdateFriendPrivacyDTO dto) {
        Friendship f = loadFriendshipParticipant(friendshipId, current);
        if (f.getStatus() != FriendshipStatus.ACCEPTED) {
            throw new BadRequestException("Solo podés cambiar privacidad con amigos aceptados.");
        }
        if (f.getUserA().getId().equals(current.getId())) {
            f.setPrivacyLevelA(dto.getPrivacyLevel());
        } else {
            f.setPrivacyLevelB(dto.getPrivacyLevel());
        }
        friendshipRepository.save(f);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FriendSearchResultDTO> searchUsers(UserAccount current, String query) {
        if (!StringUtils.hasText(query) || query.trim().length() < SEARCH_MIN_LENGTH) {
            throw new BadRequestException("La búsqueda debe tener al menos " + SEARCH_MIN_LENGTH + " caracteres.");
        }
        String q = query.trim();
        Set<Long> blockedPeers = blockedPeerIds(current.getId());
        Set<Long> acceptedPeers = peerIdsForStatus(current.getId(), FriendshipStatus.ACCEPTED);
        Set<Long> pendingPeers = peerIdsForStatus(current.getId(), FriendshipStatus.PENDING);

        List<UserAccount> hits = userAccountRepository.searchAccountsForFriends(
                q, current.getId(), PageRequest.of(0, SEARCH_MAX_RESULTS));

        List<FriendSearchResultDTO> out = new ArrayList<>();
        for (UserAccount u : hits) {
            if (blockedPeers.contains(u.getId())) {
                continue;
            }
            out.add(FriendSearchResultDTO.builder()
                    .userId(u.getId())
                    .fullName(displayName(u))
                    .avatarUrl(null)
                    .isFriend(acceptedPeers.contains(u.getId()))
                    .hasPendingRequest(pendingPeers.contains(u.getId()))
                    .build());
        }
        return out;
    }

    @Override
    @Transactional
    public FriendInviteLinkDTO generateInviteLink(UserAccount current) {
        LocalDateTime start = LocalDate.now().atStartOfDay();
        if (friendInviteTokenRepository.countByCreator_IdAndCreatedAtAfter(current.getId(), start) >= MAX_INVITE_LINKS_PER_DAY) {
            throw new BadRequestException("Alcanzaste el límite diario de enlaces de invitación.");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        FriendInviteToken entity = FriendInviteToken.builder()
                .token(token)
                .creator(current)
                .expiresAt(TimezoneUtils.nowDateTimeFallback().plusDays(INVITE_EXPIRY_DAYS))
                .maxUses(1)
                .timesUsed(0)
                .build();
        friendInviteTokenRepository.save(entity);
        return FriendInviteLinkDTO.builder()
                .token(token)
                .url(publicWebBaseUrl.replaceAll("/$", "") + "/invite/" + token)
                .expiresAt(entity.getExpiresAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public FriendInviteResolveDTO resolveInviteToken(String token) {
        if (!StringUtils.hasText(token)) {
            return FriendInviteResolveDTO.builder()
                    .valid(false)
                    .reason("not_found")
                    .build();
        }
        return friendInviteTokenRepository.findByToken(token.trim())
                .map(t -> {
                    if (t.getExpiresAt().isBefore(TimezoneUtils.nowDateTimeFallback())) {
                        return FriendInviteResolveDTO.builder()
                                .valid(false)
                                .reason("expired")
                                .build();
                    }
                    if (t.getTimesUsed() >= t.getMaxUses()) {
                        return FriendInviteResolveDTO.builder()
                                .valid(false)
                                .reason("used")
                                .build();
                    }
                    return FriendInviteResolveDTO.builder()
                            .creatorName(displayName(t.getCreator()))
                            .creatorId(t.getCreator().getId())
                            .valid(true)
                            .reason(null)
                            .build();
                })
                .orElseGet(() -> FriendInviteResolveDTO.builder()
                        .valid(false)
                        .reason("not_found")
                        .build());
    }

    @Override
    @Transactional
    public void acceptInviteToken(UserAccount current, String token) {
        if (!StringUtils.hasText(token)) {
            throw new BadRequestException("Token inválido.");
        }
        FriendInviteToken t = friendInviteTokenRepository.findByToken(token.trim())
                .orElseThrow(() -> new BadRequestException("Invitación no encontrada."));
        if (t.getExpiresAt().isBefore(TimezoneUtils.nowDateTimeFallback())) {
            throw new BadRequestException("La invitación expiró.");
        }
        if (t.getTimesUsed() >= t.getMaxUses()) {
            throw new BadRequestException("La invitación ya fue usada.");
        }
        UserAccount creator = t.getCreator();
        if (creator.getId().equals(current.getId())) {
            throw new BadRequestException("No podés usar tu propio enlace de invitación.");
        }
        assertCanInteract(current, creator);

        if (t.getMaxUses() != null && t.getMaxUses() == 1) {
            Friendship accepted = upsertAcceptedFriendship(current, creator);
            t.setTimesUsed(t.getTimesUsed() + 1);
            friendInviteTokenRepository.save(t);
            notifyFriendRequestAccepted(creator, current, accepted);
        } else {
            checkDailyFriendRequestLimit(current);
            applyFriendRequestTransition(current, creator);
            t.setTimesUsed(t.getTimesUsed() + 1);
            friendInviteTokenRepository.save(t);
        }
    }

    // ── internals ───────────────────────────────────────────────────────────

    private Friendship upsertAcceptedFriendship(UserAccount invitee, UserAccount creator) {
        long min = Math.min(invitee.getId(), creator.getId());
        long max = Math.max(invitee.getId(), creator.getId());
        UserAccount userA = invitee.getId() < creator.getId() ? invitee : creator;
        UserAccount userB = invitee.getId() < creator.getId() ? creator : invitee;

        Optional<Friendship> opt = friendshipRepository.findByUserA_IdAndUserB_Id(min, max);
        if (opt.isPresent()) {
            Friendship f = opt.get();
            if (f.getStatus() == FriendshipStatus.ACCEPTED) {
                throw new BadRequestException("Ya son amigos.");
            }
            if (f.getStatus() == FriendshipStatus.BLOCKED) {
                throw new BadRequestException("No se puede aceptar la invitación por el estado del vínculo.");
            }
            if (f.getStatus() == FriendshipStatus.PENDING) {
                throw new BadRequestException("Ya hay una solicitud pendiente entre ustedes.");
            }
        }

        Friendship f = opt.orElseGet(() -> Friendship.builder()
                .userA(userA)
                .userB(userB)
                .requestedBy(invitee)
                .build());
        f.setUserA(userA);
        f.setUserB(userB);
        f.setRequestedBy(invitee);
        f.setStatus(FriendshipStatus.ACCEPTED);
        f.setAcceptedAt(TimezoneUtils.nowDateTimeFallback());
        f.setRejectedAt(null);
        f.setBlockedByUserId(null);
        f.setPrivacyLevelA(FriendshipPrivacyLevel.FREE_BUSY);
        f.setPrivacyLevelB(FriendshipPrivacyLevel.FREE_BUSY);
        return friendshipRepository.save(f);
    }

    private void applyFriendRequestTransition(UserAccount from, UserAccount to) {
        long min = Math.min(from.getId(), to.getId());
        long max = Math.max(from.getId(), to.getId());
        UserAccount userA = from.getId() < to.getId() ? from : to;
        UserAccount userB = from.getId() < to.getId() ? to : from;

        Optional<Friendship> opt = friendshipRepository.findByUserA_IdAndUserB_Id(min, max);
        if (opt.isEmpty()) {
            createNewPending(from, to, userA, userB);
            return;
        }
        Friendship f = opt.get();
        switch (f.getStatus()) {
            case PENDING, ACCEPTED, BLOCKED -> throw new BadRequestException("Ya existe una solicitud, amistad o bloqueo con ese usuario.");
            case REJECTED -> handleRejected(from, to, f, userA, userB);
            case REMOVED -> resetToPending(from, f, userA, userB);
        }
    }

    private void handleRejected(UserAccount from, UserAccount to, Friendship f, UserAccount userA, UserAccount userB) {
        if (f.getRequestedBy().getId().equals(from.getId())) {
            if (f.getRejectedAt() != null && f.getRejectedAt().plusDays(REJECT_COOLDOWN_DAYS).isAfter(TimezoneUtils.nowDateTimeFallback())) {
                throw new BadRequestException("Esperá para volver a enviar la solicitud.");
            }
            friendshipRepository.delete(f);
            createNewPending(from, to, userA, userB);
        } else {
            f.setStatus(FriendshipStatus.PENDING);
            f.setRequestedBy(from);
            f.setRejectedAt(null);
            f.setAcceptedAt(null);
            f.setBlockedByUserId(null);
            f.setPrivacyLevelA(FriendshipPrivacyLevel.FREE_BUSY);
            f.setPrivacyLevelB(FriendshipPrivacyLevel.FREE_BUSY);
            friendshipRepository.save(f);
            notifyFriendRequestReceived(to, from, f);
        }
    }

    private void resetToPending(UserAccount from, Friendship f, UserAccount userA, UserAccount userB) {
        f.setStatus(FriendshipStatus.PENDING);
        f.setRequestedBy(from);
        f.setAcceptedAt(null);
        f.setRejectedAt(null);
        f.setBlockedByUserId(null);
        f.setPrivacyLevelA(FriendshipPrivacyLevel.FREE_BUSY);
        f.setPrivacyLevelB(FriendshipPrivacyLevel.FREE_BUSY);
        friendshipRepository.save(f);
        UserAccount to = otherUser(f, from);
        notifyFriendRequestReceived(to, from, f);
    }

    private void createNewPending(UserAccount from, UserAccount to, UserAccount userA, UserAccount userB) {
        Friendship f = Friendship.builder()
                .userA(userA)
                .userB(userB)
                .requestedBy(from)
                .status(FriendshipStatus.PENDING)
                .privacyLevelA(FriendshipPrivacyLevel.FREE_BUSY)
                .privacyLevelB(FriendshipPrivacyLevel.FREE_BUSY)
                .build();
        friendshipRepository.save(f);
        notifyFriendRequestReceived(to, from, f);
    }

    private void checkDailyFriendRequestLimit(UserAccount current) {
        LocalDateTime start = LocalDate.now().atStartOfDay();
        long n = friendshipRepository.countFriendshipsCreatedByUserSince(current.getId(), start);
        if (n >= MAX_FRIEND_REQUESTS_PER_DAY) {
            throw new BadRequestException("Alcanzaste el límite diario de solicitudes de amistad.");
        }
    }

    private void assertCanInteract(UserAccount current, UserAccount target) {
        if (target.getId().equals(current.getId())) {
            throw new BadRequestException("No podés enviarte una solicitud a vos mismo.");
        }
        if (!Boolean.TRUE.equals(target.getIsActive()) || !Boolean.TRUE.equals(target.getEmailVerified())) {
            throw new BadRequestException("Usuario no disponible.");
        }
        long min = Math.min(current.getId(), target.getId());
        long max = Math.max(current.getId(), target.getId());
        friendshipRepository.findByUserA_IdAndUserB_Id(min, max).ifPresent(f -> {
            if (f.getStatus() == FriendshipStatus.BLOCKED) {
                throw new BadRequestException("No podés interactuar con este usuario.");
            }
        });
    }

    private UserAccount resolveTargetUser(UserAccount current, FriendRequestDTO dto) {
        if (dto.getTargetUserId() != null) {
            return userAccountRepository.findById(dto.getTargetUserId())
                    .orElseThrow(() -> new EntityNotFoundException("Usuario", dto.getTargetUserId()));
        }
        if (StringUtils.hasText(dto.getEmail())) {
            return userAccountRepository.findByEmail(dto.getEmail().trim().toLowerCase(Locale.ROOT))
                    .orElseThrow(() -> new EntityNotFoundException("Usuario", "email", dto.getEmail()));
        }
        throw new BadRequestException("Indicá targetUserId o email.");
    }

    private Friendship loadFriendshipParticipant(Long friendshipId, UserAccount current) {
        Friendship f = friendshipRepository.findById(friendshipId)
                .orElseThrow(() -> new EntityNotFoundException("Friendship", friendshipId));
        if (!f.getUserA().getId().equals(current.getId()) && !f.getUserB().getId().equals(current.getId())) {
            throw new BadRequestException("No tenés permiso para esta acción.");
        }
        return f;
    }

    private UserAccount otherUser(Friendship f, UserAccount me) {
        return f.getUserA().getId().equals(me.getId()) ? f.getUserB() : f.getUserA();
    }

    private FriendResponseDTO toFriendResponse(Friendship f, UserAccount me) {
        UserAccount friend = otherUser(f, me);
        FriendshipPrivacyLevel myLevel = f.getUserA().getId().equals(me.getId())
                ? f.getPrivacyLevelA()
                : f.getPrivacyLevelB();
        FriendshipPrivacyLevel theirLevel = f.getUserA().getId().equals(me.getId())
                ? f.getPrivacyLevelB()
                : f.getPrivacyLevelA();
        return FriendResponseDTO.builder()
                .friendshipId(f.getId())
                .friendUserId(friend.getId())
                .friendName(displayName(friend))
                .friendEmail(friend.getEmail())
                .friendAvatarUrl(null)
                .myPrivacyLevel(myLevel)
                .theirPrivacyLevel(theirLevel)
                .acceptedAt(f.getAcceptedAt())
                .build();
    }

    private FriendRequestResponseDTO toRequestResponse(Friendship f, UserAccount me, String direction) {
        UserAccount other = otherUser(f, me);
        return FriendRequestResponseDTO.builder()
                .friendshipId(f.getId())
                .otherUserId(other.getId())
                .otherUserName(displayName(other))
                .otherUserEmail(maskEmail(other.getEmail()))
                .direction(direction)
                .createdAt(f.getCreatedAt())
                .build();
    }

    private Set<Long> blockedPeerIds(Long meId) {
        return friendshipRepository.findByUserInvolvedAndStatus(meId, FriendshipStatus.BLOCKED).stream()
                .map(f -> otherUserId(f, meId))
                .collect(Collectors.toSet());
    }

    private Set<Long> peerIdsForStatus(Long meId, FriendshipStatus status) {
        return friendshipRepository.findByUserInvolvedAndStatus(meId, status).stream()
                .map(f -> otherUserId(f, meId))
                .collect(Collectors.toSet());
    }

    private long otherUserId(Friendship f, Long meId) {
        return f.getUserA().getId().equals(meId) ? f.getUserB().getId() : f.getUserA().getId();
    }

    private String displayName(UserAccount u) {
        if (StringUtils.hasText(u.getFullName())) {
            return u.getFullName().trim();
        }
        return u.getEmail();
    }

    private String maskEmail(String email) {
        if (!StringUtils.hasText(email) || !email.contains("@")) {
            return "***";
        }
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String domain = email.substring(at + 1);
        if (local.isEmpty()) {
            return "*@***";
        }
        return local.charAt(0) + "***@" + domain;
    }

    private void notifyFriendRequestReceived(UserAccount recipient, UserAccount sender, Friendship friendship) {
        Map<String, Object> data = new HashMap<>();
        data.put("friendshipId", friendship.getId());
        data.put("senderUserId", sender.getId());
        data.put("senderName", displayName(sender));
        data.put("senderEmail", sender.getEmail());
        realTimeNotificationService.createAndSendNotification(
                recipient, NotificationType.FRIEND_REQUEST_RECEIVED, data);
    }

    private void notifyFriendRequestAccepted(UserAccount requester, UserAccount accepter, Friendship friendship) {
        Map<String, Object> data = new HashMap<>();
        data.put("friendshipId", friendship.getId());
        data.put("accepterUserId", accepter.getId());
        data.put("accepterName", displayName(accepter));
        data.put("accepterEmail", accepter.getEmail());
        realTimeNotificationService.createAndSendNotification(
                requester, NotificationType.FRIEND_REQUEST_ACCEPTED, data);
    }
}
