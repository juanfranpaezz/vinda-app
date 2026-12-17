package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.client.ClientAgendaEventDTO;
import com.vinda.vinda.model.dto.coordination.*;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.CoordinationService;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CoordinationServiceImpl implements CoordinationService {

    private static final int SLOT_MINUTES = 30;
    private static final int MAX_FRIENDS = 7;

    private final CoordinationSessionRepository sessionRepository;
    private final CoordinationParticipantRepository participantRepository;
    private final CoordinationGhostBlockRepository ghostBlockRepository;
    private final GroupProposalRepository groupProposalRepository;
    private final CoordinationProposalVoteRepository voteRepository;
    private final GroupEventRepository groupEventRepository;
    private final FriendshipRepository friendshipRepository;
    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final PersonalEventRepository personalEventRepository;
    private final PersonalEventService personalEventService;
    private final AppointmentService appointmentService;
    private final RealTimeNotificationService realTimeNotificationService;

    @Override
    @Transactional
    public CoordSessionDTO createSession(UserAccount creator, NewCoordinationSessionDTO dto) {
        Objects.requireNonNull(creator, "creator");
        if (dto.getFriendUserIds() == null || dto.getFriendUserIds().isEmpty()) {
            throw new BadRequestException("Indicá al menos un amigo.");
        }
        if (dto.getFriendUserIds().size() > MAX_FRIENDS) {
            throw new BadRequestException("Máximo " + MAX_FRIENDS + " amigos por sesión (8 personas incluyéndote).");
        }
        if (dto.getDateRangeStart() == null || dto.getDateRangeEnd() == null) {
            throw new BadRequestException("El rango de fechas es obligatorio.");
        }
        if (dto.getDateRangeEnd().isBefore(dto.getDateRangeStart())) {
            throw new BadRequestException("La fecha fin debe ser posterior o igual al inicio.");
        }
        Set<Long> unique = new HashSet<>(dto.getFriendUserIds());
        if (unique.size() != dto.getFriendUserIds().size()) {
            throw new BadRequestException("Lista de amigos duplicada.");
        }
        for (Long friendId : dto.getFriendUserIds()) {
            if (friendId == null || friendId.equals(creator.getId())) {
                throw new BadRequestException("Lista de amigos inválida.");
            }
        }

        // Fix Problem #3 (Round 3): batch-load all friendships and users in 2 queries instead of 3*N.
        // Previously: 3 queries per friend (2× findAcceptedBetween + 1× findById) = up to 21 queries for 7 friends.
        List<Friendship> friendships = friendshipRepository.findAcceptedBetweenAll(
                creator.getId(), dto.getFriendUserIds(), FriendshipStatus.ACCEPTED);
        Map<Long, Friendship> friendshipByFriendId = new java.util.HashMap<>();
        for (Friendship f : friendships) {
            Long otherId = f.getUserA().getId().equals(creator.getId()) ? f.getUserB().getId() : f.getUserA().getId();
            friendshipByFriendId.put(otherId, f);
        }
        // Validate all friendships exist before saving anything
        for (Long friendId : dto.getFriendUserIds()) {
            if (!friendshipByFriendId.containsKey(friendId)) {
                throw new BadRequestException("No tenés una amistad aceptada con el usuario " + friendId + ".");
            }
        }

        List<UserAccount> friends = userAccountRepository.findAllById(dto.getFriendUserIds());
        Map<Long, UserAccount> friendById = new java.util.HashMap<>();
        for (UserAccount u : friends) {
            friendById.put(u.getId(), u);
        }

        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        CoordinationSession session = CoordinationSession.builder()
                .creator(creator)
                .status(CoordinationSessionStatus.OPEN)
                .dateRangeStart(dto.getDateRangeStart())
                .dateRangeEnd(dto.getDateRangeEnd())
                .title(trimToNull(dto.getTitle()))
                .expiresAt(now.plusDays(7))
                .build();
        session = sessionRepository.save(session);

        for (Long friendId : dto.getFriendUserIds()) {
            UserAccount friend = friendById.get(friendId);
            if (friend == null) {
                throw new EntityNotFoundException("UserAccount", friendId);
            }
            Friendship f = friendshipByFriendId.get(friendId);
            CoordinationParticipant part = CoordinationParticipant.builder()
                    .session(session)
                    .user(friend)
                    .friendship(f)
                    .status(CoordinationParticipantStatus.INVITED)
                    .build();
            participantRepository.save(part);

            Map<String, Object> data = new HashMap<>();
            data.put("sessionId", session.getId());
            data.put("creatorName", displayName(creator));
            data.put("title", session.getTitle() != null ? session.getTitle() : "");
            realTimeNotificationService.createAndSendNotification(friend, NotificationType.COORDINATION_INVITE, data);
        }

        return toSessionDto(session, creator, true);
    }

    @Override
    @Transactional
    public List<CoordSessionDTO> listSessions(UserAccount user, CoordinationSessionStatus statusOrNull) {
        List<CoordinationSession> list = statusOrNull == null
                ? sessionRepository.findAllInvolvingUser(user.getId())
                : sessionRepository.findAllInvolvingUserAndStatus(user.getId(), statusOrNull);
        List<CoordSessionDTO> out = new ArrayList<>();
        for (CoordinationSession s : list) {
            expireIfNeeded(s);
            out.add(toSessionDto(s, user, false));
        }
        return out;
    }

    @Override
    @Transactional
    public CoordSessionDTO getSession(UserAccount user, Long sessionId, boolean includeMyGhosts) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireAccess(user, s);
        return toSessionDto(s, user, includeMyGhosts);
    }

    @Override
    @Transactional
    public void joinSession(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireOpen(s);
        CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user)
                .orElseThrow(() -> new BadRequestException("No estás invitado a esta sesión."));
        if (p.getStatus() != CoordinationParticipantStatus.INVITED) {
            throw new BadRequestException("La invitación ya fue respondida.");
        }
        p.setStatus(CoordinationParticipantStatus.JOINED);
        p.setJoinedAt(TimezoneUtils.nowDateTimeFallback());
        participantRepository.save(p);
    }

    @Override
    @Transactional
    public void declineSession(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireOpen(s);
        CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user)
                .orElseThrow(() -> new BadRequestException("No estás invitado a esta sesión."));
        if (p.getStatus() != CoordinationParticipantStatus.INVITED) {
            throw new BadRequestException("La invitación ya fue respondida.");
        }
        p.setStatus(CoordinationParticipantStatus.DECLINED);
        participantRepository.save(p);
    }

    @Override
    @Transactional
    public void cancelSession(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        if (!s.getCreator().getId().equals(user.getId())) {
            throw new BadRequestException("Solo el organizador puede cancelar la sesión.");
        }
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("La sesión ya no está abierta.");
        }
        s.setStatus(CoordinationSessionStatus.CANCELLED);
        sessionRepository.save(s);

        Map<String, Object> template = new HashMap<>();
        template.put("creatorName", displayName(user));
        template.put("sessionId", s.getId());
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() == CoordinationParticipantStatus.INVITED
                    || p.getStatus() == CoordinationParticipantStatus.JOINED) {
                realTimeNotificationService.createAndSendNotification(p.getUser(), NotificationType.COORDINATION_CANCELLED, template);
            }
        }
    }

    @Override
    @Transactional
    public CoordinationGhostBlockResponseDTO addGhostBlock(UserAccount user, Long sessionId, CoordinationGhostBlockReqDTO dto) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireOpen(s);
        requireCanAdjustAvailability(user, s);
        if (dto.getDate() == null || dto.getStartTime() == null || dto.getEndTime() == null) {
            throw new BadRequestException("Fecha y horarios obligatorios.");
        }
        if (!dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BadRequestException("La hora de fin debe ser posterior al inicio.");
        }
        if (dto.getDate().isBefore(s.getDateRangeStart()) || dto.getDate().isAfter(s.getDateRangeEnd())) {
            throw new BadRequestException("La fecha está fuera del rango de la sesión.");
        }
        CoordinationGhostBlock g = CoordinationGhostBlock.builder()
                .userAccount(user)
                .session(s)
                .date(dto.getDate())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .build();
        g = ghostBlockRepository.save(g);
        return toGhostDto(g);
    }

    @Override
    @Transactional
    public List<CoordinationGhostBlockResponseDTO> listMyGhostBlocks(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireAccess(user, s);
        return ghostBlockRepository.findBySessionAndUserAccount(s, user).stream().map(this::toGhostDto).toList();
    }

    @Override
    @Transactional
    public void removeGhostBlock(UserAccount user, Long sessionId, Long blockId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireOpen(s);
        CoordinationGhostBlock g = ghostBlockRepository.findById(blockId)
                .orElseThrow(() -> new EntityNotFoundException("CoordinationGhostBlock", blockId));
        if (!g.getSession().getId().equals(s.getId())) {
            throw new BadRequestException("El bloque no pertenece a esta sesión.");
        }
        if (!g.getUserAccount().getId().equals(user.getId())) {
            throw new BadRequestException("No podés eliminar bloques de otro usuario.");
        }
        ghostBlockRepository.delete(g);
    }

    @Override
    @Transactional
    public OvResponseDTO computeOverlay(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireOverlayAccess(user, s);
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("La sesión no está abierta.");
        }

        LinkedHashSet<Long> memberIds = activeMemberIds(s);
        LocalDate start = s.getDateRangeStart();
        LocalDate end = s.getDateRangeEnd();

        // Batch load all member accounts — avoids N+1 (1 query instead of 1 per member)
        Map<Long, UserAccount> userMap = userAccountRepository.findAllByIdIn(memberIds)
                .stream().collect(java.util.stream.Collectors.toMap(UserAccount::getId, u -> u));
        Map<Long, Map<LocalDate, List<Seg>>> busyByUser = new HashMap<>();
        for (Long uid : memberIds) {
            UserAccount ua = Optional.ofNullable(userMap.get(uid))
                    .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + uid));
            busyByUser.put(uid, buildBusyByDay(ua, s, start, end));
        }

        List<OvDayDTO> days = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            List<OvSlotDTO> slots = new ArrayList<>();
            LocalDateTime dayStart = d.atStartOfDay();
            LocalDateTime dayEnd = d.plusDays(1).atStartOfDay();
            for (LocalDateTime cursor = dayStart; cursor.isBefore(dayEnd); cursor = cursor.plusMinutes(SLOT_MINUTES)) {
                LocalDateTime next = cursor.plusMinutes(SLOT_MINUTES);
                LocalTime st = cursor.toLocalTime();
                LocalTime et = next.toLocalDate().equals(d) ? next.toLocalTime() : LocalTime.MIDNIGHT;
                List<SlConflictDTO> conflicts = new ArrayList<>();
                boolean anyFixed = false;
                boolean anyFlex = false;
                for (Long uid : memberIds) {
                    Occ occ = classify(cursor, next, busyByUser.get(uid));
                    if (occ == Occ.FIXED) {
                        anyFixed = true;
                        conflicts.add(SlConflictDTO.builder().userId(uid).priority("FIXED").build());
                    } else if (occ == Occ.FLEX) {
                        anyFlex = true;
                        conflicts.add(SlConflictDTO.builder().userId(uid).priority("FLEXIBLE").build());
                    }
                }
                OverlaySlotStatus status;
                if (anyFixed) {
                    status = OverlaySlotStatus.BUSY;
                } else if (anyFlex) {
                    status = OverlaySlotStatus.FLEXIBLE;
                } else {
                    status = OverlaySlotStatus.FREE;
                }
                slots.add(OvSlotDTO.builder()
                        .startTime(st)
                        .endTime(et)
                        .status(status.name())
                        .conflictCount(conflicts.size())
                        .conflicts(conflicts)
                        .build());
            }
            days.add(OvDayDTO.builder().date(d).slots(slots).build());
        }
        return OvResponseDTO.builder().days(days).build();
    }

    @Override
    @Transactional
    public GroupProposalViewDTO createProposal(UserAccount user, Long sessionId, CoordinationProposalRequestDTO dto) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireOpen(s);
        requireActiveMember(user, s);
        validateProposalWindow(s, dto.getDate(), dto.getStartTime(), dto.getEndTime());

        GroupProposal p = GroupProposal.builder()
                .session(s)
                .proposedBy(user)
                .date(dto.getDate())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .message(trimToNull(dto.getMessage()))
                .status(GroupProposalStatus.PENDING)
                .build();
        p = groupProposalRepository.save(p);

        Map<String, Object> data = new HashMap<>();
        data.put("sessionId", s.getId());
        data.put("proposalId", p.getId());
        data.put("proposerName", displayName(user));
        // WAVE-B4 fix CAT09-P-011 (audit 2026-04-25): batch load all members in 1 query (was N findById).
        List<Long> recipientIds = activeMemberIds(s).stream()
                .filter(uid -> !uid.equals(user.getId()))
                .toList();
        if (!recipientIds.isEmpty()) {
            Map<Long, UserAccount> recipientsById = userAccountRepository.findAllByIdIn(recipientIds).stream()
                    .collect(java.util.stream.Collectors.toMap(UserAccount::getId, ua -> ua));
            for (Long uid : recipientIds) {
                UserAccount target = recipientsById.get(uid);
                if (target == null) continue; // tolerant: member may have been deleted mid-flight
                realTimeNotificationService.createAndSendNotification(target, NotificationType.COORDINATION_PROPOSAL, data);
            }
        }

        return toProposalView(p, s);
    }

    /**
     * WAVE-C4 fix CAT09-P-028 (audit 2026-04-25): defensive cap on proposal listing.
     * A 20-person session generating counter-proposals can produce 50-100 historical rows.
     * Cap at 100 (most-recent first via ORDER BY createdAt DESC) — every realistic UX shows
     * at most the latest dozen, and 100 leaves room for power-users without unbounded growth.
     * If a session ever exceeds 100, the older proposals are dropped silently (history view is
     * not a contract). The full count remains available via groupProposalRepository.countBySession.
     */
    private static final int MAX_PROPOSALS_PER_LIST = 100;

    @Override
    @Transactional
    public List<GroupProposalViewDTO> listProposals(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        expireIfNeeded(s);
        requireAccess(user, s);
        return groupProposalRepository
                .findBySessionOrderByCreatedAtDesc(s,
                        org.springframework.data.domain.PageRequest.of(0, MAX_PROPOSALS_PER_LIST))
                .stream()
                .map(p -> toProposalView(p, s))
                .toList();
    }

    @Override
    @Transactional
    public void respondToProposal(UserAccount user, Long proposalId, CoordinationProposalRespondDTO dto) {
        GroupProposal proposal = groupProposalRepository.findById(proposalId)
                .orElseThrow(() -> new EntityNotFoundException("GroupProposal", proposalId));
        CoordinationSession session = proposal.getSession();
        expireIfNeeded(session);
        requireOpen(session);
        requireAccess(user, session);

        if (proposal.getStatus() != GroupProposalStatus.PENDING) {
            throw new BadRequestException("Esta propuesta ya no admite respuestas.");
        }

        boolean anyCounter = dto.getCounterDate() != null || dto.getCounterStartTime() != null || dto.getCounterEndTime() != null;
        boolean hasCounter = dto.getCounterDate() != null && dto.getCounterStartTime() != null && dto.getCounterEndTime() != null;
        if (anyCounter && !hasCounter) {
            throw new BadRequestException("Contrapropuesta incompleta: indicá fecha, hora inicio y fin.");
        }
        if (hasCounter) {
            if (!dto.getCounterEndTime().isAfter(dto.getCounterStartTime())) {
                throw new BadRequestException("Horario de contrapropuesta inválido.");
            }
            validateProposalWindow(session, dto.getCounterDate(), dto.getCounterStartTime(), dto.getCounterEndTime());
        }

        if (voteRepository.findByProposalAndUser(proposal, user).isPresent()) {
            throw new BadRequestException("Ya respondiste esta propuesta.");
        }

        LinkedHashSet<Long> required = acceptanceRequiredUserIds(session, proposal);
        if (!required.contains(user.getId())) {
            throw new BadRequestException("No debés responder esta propuesta.");
        }

        if (hasCounter) {
            proposal.setStatus(GroupProposalStatus.SUPERSEDED);
            groupProposalRepository.save(proposal);

            GroupProposal neo = GroupProposal.builder()
                    .session(session)
                    .proposedBy(user)
                    .date(dto.getCounterDate())
                    .startTime(dto.getCounterStartTime())
                    .endTime(dto.getCounterEndTime())
                    .message(trimToNull(dto.getMessage()))
                    .status(GroupProposalStatus.PENDING)
                    .build();
            neo = groupProposalRepository.save(neo);

            Map<String, Object> data = new HashMap<>();
            data.put("sessionId", session.getId());
            data.put("proposalId", neo.getId());
            data.put("proposerName", displayName(user));
            // WAVE-B4 fix CAT09-P-011 (audit 2026-04-25): batch load (was N findById in counter-proposal loop).
            List<Long> recipientIds = activeMemberIds(session).stream()
                    .filter(uid -> !uid.equals(user.getId()))
                    .toList();
            if (!recipientIds.isEmpty()) {
                Map<Long, UserAccount> recipientsById = userAccountRepository.findAllByIdIn(recipientIds).stream()
                        .collect(java.util.stream.Collectors.toMap(UserAccount::getId, ua -> ua));
                for (Long uid : recipientIds) {
                    UserAccount target = recipientsById.get(uid);
                    if (target == null) continue;
                    realTimeNotificationService.createAndSendNotification(
                            target,
                            NotificationType.COORDINATION_COUNTER,
                            data);
                }
            }
            return;
        }

        if (dto.getResponse() == CoordinationVoteType.MOVE_FLEXIBLE) {
            if (dto.getFlexibleEventId() == null) {
                throw new BadRequestException("Indicá el evento flexible (flexibleEventId).");
            }
            PersonalEvent ev = personalEventRepository
                    .findByIdAndUserAccountId(dto.getFlexibleEventId(), user.getId())
                    .orElseThrow(() -> new EntityNotFoundException("PersonalEvent", dto.getFlexibleEventId()));
            if (ev.getPriority() != PersonalEventPriority.FLEXIBLE) {
                throw new BadRequestException("Solo eventos marcados como flexibles pueden moverse.");
            }
            if (!eventOverlapsProposal(ev, proposal)) {
                throw new BadRequestException("El evento no coincide con el horario propuesto.");
            }
        }

        if (dto.getResponse() == CoordinationVoteType.REJECTED) {
            CoordinationProposalVote vote = CoordinationProposalVote.builder()
                    .proposal(proposal)
                    .user(user)
                    .vote(CoordinationVoteType.REJECTED)
                    .respondedAt(TimezoneUtils.nowDateTimeFallback())
                    .build();
            voteRepository.save(vote);
            proposal.setStatus(GroupProposalStatus.REJECTED);
            groupProposalRepository.save(proposal);
            return;
        }

        PersonalEvent flexRef = null;
        if (dto.getResponse() == CoordinationVoteType.MOVE_FLEXIBLE) {
            flexRef = personalEventRepository.findByIdAndUserAccountId(dto.getFlexibleEventId(), user.getId()).orElseThrow();
        }

        CoordinationProposalVote vote = CoordinationProposalVote.builder()
                .proposal(proposal)
                .user(user)
                .vote(dto.getResponse())
                .flexibleEvent(flexRef)
                .respondedAt(TimezoneUtils.nowDateTimeFallback())
                .build();
        voteRepository.save(vote);

        tryResolveAccepted(session, proposal);
    }

    // --- helpers ---

    private enum Occ {
        FREE, FLEX, FIXED
    }

    private static class Seg {
        final LocalTime a;
        final LocalTime b;
        final boolean fixed;

        Seg(LocalTime a, LocalTime b, boolean fixed) {
            this.a = a;
            this.b = b;
            this.fixed = fixed;
        }
    }

    private void tryResolveAccepted(CoordinationSession session, GroupProposal proposal) {
        if (session.getStatus() != CoordinationSessionStatus.OPEN || proposal.getStatus() != GroupProposalStatus.PENDING) {
            return;
        }
        LinkedHashSet<Long> required = acceptanceRequiredUserIds(session, proposal);
        if (required.isEmpty()) {
            return;
        }
        // Batch load users and votes — avoids N+1 (2 queries instead of 2×N)
        Map<Long, UserAccount> requiredUserMap = userAccountRepository.findAllByIdIn(required)
                .stream().collect(java.util.stream.Collectors.toMap(UserAccount::getId, u -> u));
        Map<Long, CoordinationProposalVote> votesByUserId = voteRepository.findAllByProposal(proposal)
                .stream().collect(java.util.stream.Collectors.toMap(v -> v.getUser().getId(), v -> v, (a, b) -> a));
        for (Long uid : required) {
            UserAccount ua = Optional.ofNullable(requiredUserMap.get(uid))
                    .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + uid));
            CoordinationProposalVote v = votesByUserId.get(uid);
            if (v == null) {
                return;
            }
            if (v.getVote() != CoordinationVoteType.ACCEPTED && v.getVote() != CoordinationVoteType.MOVE_FLEXIBLE) {
                return;
            }
        }
        resolveSessionWithProposal(session, proposal);
    }

    private void resolveSessionWithProposal(CoordinationSession session, GroupProposal proposal) {
        for (CoordinationProposalVote v : voteRepository.findByProposal(proposal)) {
            if (v.getVote() == CoordinationVoteType.MOVE_FLEXIBLE && v.getFlexibleEvent() != null) {
                PersonalEvent fe = v.getFlexibleEvent();
                v.setFlexibleEvent(null);
                voteRepository.save(v);
                personalEventRepository.delete(fe);
            }
        }

        String groupTitle = session.getTitle() != null && !session.getTitle().isBlank()
                ? session.getTitle()
                : "Evento grupal";
        GroupEvent ge = GroupEvent.builder()
                .session(session)
                .proposal(proposal)
                .title(groupTitle)
                .date(proposal.getDate())
                .startTime(proposal.getStartTime())
                .endTime(proposal.getEndTime())
                .build();
        ge = groupEventRepository.save(ge);

        LinkedHashSet<Long> recipients = activeMemberIds(session);
        // Batch load all recipient accounts — avoids N+1 (1 query instead of 2×N)
        Map<Long, UserAccount> recipientMap = userAccountRepository.findAllByIdIn(recipients)
                .stream().collect(java.util.stream.Collectors.toMap(UserAccount::getId, u -> u));
        List<String> names = new ArrayList<>();
        for (Long uid : recipients) {
            names.add(displayName(Optional.ofNullable(recipientMap.get(uid))
                    .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + uid))));
        }
        String notes = "Evento grupal con " + String.join(", ", names);

        for (Long uid : recipients) {
            UserAccount ua = Optional.ofNullable(recipientMap.get(uid))
                    .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + uid));
            PersonalEvent pe = PersonalEvent.builder()
                    .userAccount(ua)
                    .title(groupTitle)
                    .date(proposal.getDate())
                    .startTime(proposal.getStartTime())
                    .endTime(proposal.getEndTime())
                    .priority(PersonalEventPriority.FIXED)
                    .recurrence(PersonalEventRecurrence.NONE)
                    .notes(notes)
                    .groupEventId(ge.getId())
                    .build();
            personalEventRepository.save(pe);
        }

        proposal.setStatus(GroupProposalStatus.ACCEPTED);
        groupProposalRepository.save(proposal);
        session.setStatus(CoordinationSessionStatus.RESOLVED);
        sessionRepository.save(session);
        // deleteBySession usa @Modifying(clearAutomatically=true): limpia el PC antes del flush
        // implícito al commit y puede descartar el UPDATE de status RESOLVED.
        sessionRepository.flush();
        ghostBlockRepository.deleteBySession(session);

        Map<String, Object> data = new HashMap<>();
        data.put("sessionId", session.getId());
        data.put("proposalId", proposal.getId());
        for (Long uid : recipients) {
            realTimeNotificationService.createAndSendNotification(
                    Optional.ofNullable(recipientMap.get(uid))
                            .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + uid)),
                    NotificationType.COORDINATION_CONFIRMED,
                    data);
        }
    }

    private boolean eventOverlapsProposal(PersonalEvent ev, GroupProposal proposal) {
        List<LocalDate> occ = personalEventService.expandOccurrenceDatesForRange(
                ev, proposal.getDate(), proposal.getDate());
        if (!occ.contains(proposal.getDate())) {
            return false;
        }
        return overlaps(proposal.getStartTime(), proposal.getEndTime(), ev.getStartTime(), ev.getEndTime());
    }

    private static boolean overlaps(LocalTime s, LocalTime e, LocalTime os, LocalTime oe) {
        return s.isBefore(oe) && os.isBefore(e);
    }

    private Map<LocalDate, List<Seg>> buildBusyByDay(UserAccount user, CoordinationSession session, LocalDate start, LocalDate end) {
        Map<LocalDate, List<Seg>> map = new HashMap<>();
        ClientProfile prof = clientProfileRepository.findByUserAccountId(user.getId()).orElse(null);
        if (prof != null) {
            List<Appointment> apts = appointmentService.getClientAppointmentsByDateRange(
                    prof, start, end, AppointmentStatus.CONFIRMED);
            for (Appointment ap : apts) {
                map.computeIfAbsent(ap.getDate(), k -> new ArrayList<>())
                        .add(new Seg(ap.getStartTime(), ap.getEndTime(), true));
            }
        }
        for (AppointmentResponseDTO ap : appointmentService.getAppointmentsForLinkedUser(user, start, end)) {
            map.computeIfAbsent(ap.getDate(), k -> new ArrayList<>())
                    .add(new Seg(ap.getStartTime(), ap.getEndTime(), true));
        }
        for (ClientAgendaEventDTO ev : personalEventService.buildAgendaEvents(user.getId(), start, end)) {
            if (!"CUSTOM_EVENT".equals(ev.getType())) {
                continue;
            }
            boolean fixed = !"FLEXIBLE".equals(ev.getPriority());
            map.computeIfAbsent(ev.getDate(), k -> new ArrayList<>())
                    .add(new Seg(ev.getStartTime(), ev.getEndTime(), fixed));
        }
        for (CoordinationGhostBlock g : ghostBlockRepository.findBySession(session)) {
            if (!g.getUserAccount().getId().equals(user.getId())) {
                continue;
            }
            map.computeIfAbsent(g.getDate(), k -> new ArrayList<>())
                    .add(new Seg(g.getStartTime(), g.getEndTime(), true));
        }
        return map;
    }

    private static Occ classify(LocalDateTime slotStart, LocalDateTime slotEnd, Map<LocalDate, List<Seg>> byDay) {
        LocalDate d = slotStart.toLocalDate();
        List<Seg> segs = byDay.getOrDefault(d, List.of());
        boolean flex = false;
        for (Seg seg : segs) {
            LocalDateTime es = d.atTime(seg.a);
            LocalDateTime ee = d.atTime(seg.b);
            if (slotStart.isBefore(ee) && es.isBefore(slotEnd)) {
                if (seg.fixed) {
                    return Occ.FIXED;
                }
                flex = true;
            }
        }
        return flex ? Occ.FLEX : Occ.FREE;
    }

    private LinkedHashSet<Long> activeMemberIds(CoordinationSession s) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        ids.add(s.getCreator().getId());
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() == CoordinationParticipantStatus.JOINED) {
                ids.add(p.getUser().getId());
            }
        }
        return ids;
    }

    /**
     * Usuarios que deben votar (excluye al proposer). Vacío si el organizador propuso y nadie se unió aún.
     */
    private LinkedHashSet<Long> acceptanceRequiredUserIds(CoordinationSession s, GroupProposal proposal) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        Long proposerId = proposal.getProposedBy().getId();
        Long creatorId = s.getCreator().getId();
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() != CoordinationParticipantStatus.JOINED) {
                continue;
            }
            if (p.getUser().getId().equals(proposerId)) {
                continue;
            }
            ids.add(p.getUser().getId());
        }
        if (!creatorId.equals(proposerId)) {
            ids.add(creatorId);
        }
        return ids;
    }

    private CoordinationSession loadSession(Long id) {
        return sessionRepository.findById(id).orElseThrow(() -> new EntityNotFoundException("CoordinationSession", id));
    }

    private void expireIfNeeded(CoordinationSession s) {
        if (s.getStatus() == CoordinationSessionStatus.OPEN && s.getExpiresAt().isBefore(TimezoneUtils.nowDateTimeFallback())) {
            s.setStatus(CoordinationSessionStatus.EXPIRED);
            sessionRepository.save(s);
        }
    }

    private void requireOpen(CoordinationSession s) {
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("La sesión no está abierta.");
        }
    }

    private void requireAccess(UserAccount u, CoordinationSession s) {
        if (s.getCreator().getId().equals(u.getId())) {
            return;
        }
        participantRepository.findBySessionAndUser(s, u)
                .orElseThrow(() -> new BadRequestException("No tenés acceso a esta sesión."));
    }

    private void requireOverlayAccess(UserAccount u, CoordinationSession s) {
        if (!isActiveMember(u, s)) {
            throw new BadRequestException("Solo participantes activos pueden ver el overlay.");
        }
    }

    private void requireActiveMember(UserAccount u, CoordinationSession s) {
        if (!isActiveMember(u, s)) {
            throw new BadRequestException("Debés ser participante activo (unido) o el organizador.");
        }
    }

    private boolean isActiveMember(UserAccount u, CoordinationSession s) {
        if (s.getCreator().getId().equals(u.getId())) {
            return true;
        }
        return participantRepository.findBySessionAndUser(s, u)
                .map(p -> p.getStatus() == CoordinationParticipantStatus.JOINED)
                .orElse(false);
    }

    private void requireCanAdjustAvailability(UserAccount u, CoordinationSession s) {
        if (s.getCreator().getId().equals(u.getId())) {
            return;
        }
        CoordinationParticipant p = participantRepository.findBySessionAndUser(s, u)
                .orElseThrow(() -> new BadRequestException("No participás en esta sesión."));
        if (p.getStatus() != CoordinationParticipantStatus.INVITED && p.getStatus() != CoordinationParticipantStatus.JOINED) {
            throw new BadRequestException("No podés modificar disponibilidad.");
        }
    }

    private void validateProposalWindow(CoordinationSession s, LocalDate date, LocalTime st, LocalTime et) {
        if (date.isBefore(s.getDateRangeStart()) || date.isAfter(s.getDateRangeEnd())) {
            throw new BadRequestException("La fecha está fuera del rango de la sesión.");
        }
        if (!et.isAfter(st)) {
            throw new BadRequestException("La hora de fin debe ser posterior al inicio.");
        }
    }

    private CoordSessionDTO toSessionDto(CoordinationSession s, UserAccount viewer, boolean includeMyGhosts) {
        List<CoordParticipantDTO> parts = participantRepository.findBySession(s).stream()
                .map(p -> CoordParticipantDTO.builder()
                        .userId(p.getUser().getId())
                        .userName(displayName(p.getUser()))
                        .status(p.getStatus().name())
                        .joinedAt(p.getJoinedAt())
                        .build())
                .toList();
        List<CoordinationGhostBlockResponseDTO> ghosts = List.of();
        if (includeMyGhosts) {
            ghosts = ghostBlockRepository.findBySessionAndUserAccount(s, viewer).stream().map(this::toGhostDto).toList();
        }
        return CoordSessionDTO.builder()
                .id(s.getId())
                .creatorId(s.getCreator().getId())
                .creatorName(displayName(s.getCreator()))
                .title(s.getTitle())
                .status(s.getStatus().name())
                .dateRangeStart(s.getDateRangeStart())
                .dateRangeEnd(s.getDateRangeEnd())
                .expiresAt(s.getExpiresAt())
                .createdAt(s.getCreatedAt())
                .participants(parts)
                .myGhostBlocks(ghosts)
                .build();
    }

    private CoordinationGhostBlockResponseDTO toGhostDto(CoordinationGhostBlock g) {
        return CoordinationGhostBlockResponseDTO.builder()
                .id(g.getId())
                .date(g.getDate())
                .startTime(g.getStartTime())
                .endTime(g.getEndTime())
                .build();
    }

    private GroupProposalViewDTO toProposalView(GroupProposal p, CoordinationSession s) {
        return GroupProposalViewDTO.builder()
                .id(p.getId())
                .proposedById(p.getProposedBy().getId())
                .proposedByName(displayName(p.getProposedBy()))
                .date(p.getDate())
                .startTime(p.getStartTime())
                .endTime(p.getEndTime())
                .message(p.getMessage())
                .status(p.getStatus().name())
                .responses(buildVoteViews(p, s))
                .createdAt(p.getCreatedAt())
                .build();
    }

    private List<ProposalVoteViewDTO> buildVoteViews(GroupProposal proposal, CoordinationSession session) {
        LinkedHashSet<Long> required = acceptanceRequiredUserIds(session, proposal);
        // Batch load users and votes — avoids N+1 (2 queries instead of 2×N)
        Map<Long, UserAccount> userMap = userAccountRepository.findAllByIdIn(required)
                .stream().collect(java.util.stream.Collectors.toMap(UserAccount::getId, u -> u));
        Map<Long, CoordinationProposalVote> voteMap = voteRepository.findAllByProposal(proposal)
                .stream().collect(java.util.stream.Collectors.toMap(v -> v.getUser().getId(), v -> v, (a, b) -> a));
        List<ProposalVoteViewDTO> out = new ArrayList<>();
        for (Long uid : required) {
            UserAccount ua = Optional.ofNullable(userMap.get(uid))
                    .orElseThrow(() -> new EntityNotFoundException("UserAccount not found: " + uid));
            CoordinationProposalVote v = voteMap.get(uid);
            out.add(ProposalVoteViewDTO.builder()
                    .userId(uid)
                    .userName(displayName(ua))
                    .response(v != null ? v.getVote().name() : null)
                    .build());
        }
        return out;
    }

    private static String displayName(UserAccount u) {
        if (u.getFullName() != null && !u.getFullName().isBlank()) {
            return u.getFullName().trim();
        }
        return u.getEmail();
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
