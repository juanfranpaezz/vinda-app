# one-off generator
import pathlib
ROOT = pathlib.Path(__file__).resolve().parents[1]
p = ROOT / "src/main/java/com/vinda/vinda/service/impl/CoordinationServiceImpl.java"
# minimal version without Spanish special chars in strings - use ASCII messages
SRC = r'''package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.client.ClientAgendaEventDTO;
import com.vinda.vinda.model.dto.client.PersonalEventRequestDTO;
import com.vinda.vinda.model.dto.coordination.*;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.CoordinationService;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CoordinationServiceImpl implements CoordinationService {

    private static final int MAX_FRIENDS = 7;
    private static final int MAX_RANGE_DAYS = 7;
    private static final int MAX_PROPOSALS = 10;
    private static final int SLOT_MINUTES = 30;
    private static final LocalTime DAY_START = LocalTime.of(7, 0);
    private static final LocalTime DAY_END = LocalTime.of(23, 0);

    private final CoordinationSessionRepository sessionRepository;
    private final CoordinationParticipantRepository participantRepository;
    private final CoordinationGhostBlockRepository ghostBlockRepository;
    private final GroupProposalRepository proposalRepository;
    private final CoordinationProposalVoteRepository voteRepository;
    private final GroupEventRepository groupEventRepository;
    private final FriendshipRepository friendshipRepository;
    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final AppointmentService appointmentService;
    private final PersonalEventService personalEventService;
    private final RealTimeNotificationService notificationService;

    private void expireIfNeeded(CoordinationSession s) {
        if (s.getStatus() == CoordinationSessionStatus.OPEN && s.getExpiresAt().isBefore(LocalDateTime.now())) {
            s.setStatus(CoordinationSessionStatus.EXPIRED);
            sessionRepository.save(s);
        }
    }

    private boolean canAccess(UserAccount u, CoordinationSession s) {
        if (s.getCreator().getId().equals(u.getId())) {
            return true;
        }
        return participantRepository.findBySessionAndUser(s, u).isPresent();
    }

    private boolean isCreator(UserAccount u, CoordinationSession s) {
        return s.getCreator().getId().equals(u.getId());
    }

    private String dn(UserAccount u) {
        if (u.getFullName() != null && !u.getFullName().isBlank()) {
            return u.getFullName().trim();
        }
        return u.getEmail();
    }

    private CoordinationSession loadSession(Long id) {
        CoordinationSession s = sessionRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("CoordinationSession", id));
        expireIfNeeded(s);
        return s;
    }

    @Override
    @Transactional
    public CoordSessionDTO createSession(UserAccount creator, NewCoordinationSessionDTO dto) {
        if (dto.getFriendUserIds() == null || dto.getFriendUserIds().isEmpty()) {
            throw new BadRequestException("At least one friend required.");
        }
        if (dto.getFriendUserIds().size() > MAX_FRIENDS) {
            throw new BadRequestException("Max " + MAX_FRIENDS + " friends (8 people including you).");
        }
        if (dto.getDateRangeStart() == null || dto.getDateRangeEnd() == null
                || dto.getDateRangeEnd().isBefore(dto.getDateRangeStart())) {
            throw new BadRequestException("Invalid date range.");
        }
        long days = ChronoUnit.DAYS.between(dto.getDateRangeStart(), dto.getDateRangeEnd()) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new BadRequestException("Range cannot exceed " + MAX_RANGE_DAYS + " days.");
        }
        CoordinationSession session = CoordinationSession.builder()
                .creator(creator)
                .status(CoordinationSessionStatus.OPEN)
                .dateRangeStart(dto.getDateRangeStart())
                .dateRangeEnd(dto.getDateRangeEnd())
                .title(dto.getTitle() != null ? dto.getTitle().trim() : null)
                .expiresAt(LocalDateTime.now().plusDays(7))
                .build();
        session = sessionRepository.save(session);

        for (Long friendId : new LinkedHashSet<>(dto.getFriendUserIds())) {
            if (friendId.equals(creator.getId())) {
                throw new BadRequestException("Cannot invite yourself.");
            }
            UserAccount friend = userAccountRepository.findById(friendId)
                    .orElseThrow(() -> new EntityNotFoundException("UserAccount", friendId));
            Friendship f = friendshipRepository
                    .findAcceptedBetween(creator.getId(), friendId, FriendshipStatus.ACCEPTED)
                    .orElseThrow(() -> new BadRequestException("Not accepted friends with user " + friendId));
            CoordinationParticipant p = CoordinationParticipant.builder()
                    .session(session)
                    .user(friend)
                    .friendship(f)
                    .status(CoordinationParticipantStatus.INVITED)
                    .build();
            participantRepository.save(p);
            Map<String, Object> data = new HashMap<>();
            data.put("sessionId", session.getId());
            data.put("creatorName", dn(creator));
            notificationService.createAndSendNotification(friend, NotificationType.COORDINATION_INVITE, data);
        }
        return toSessionDto(session, creator, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoordSessionDTO> listSessions(UserAccount user, CoordinationSessionStatus statusOrNull) {
        List<CoordinationSession> list = statusOrNull == null
                ? sessionRepository.findAllInvolvingUser(user.getId())
                : sessionRepository.findAllInvolvingUserAndStatus(user.getId(), statusOrNull);
        return list.stream().map(s -> {
            expireIfNeeded(s);
            return toSessionDto(s, user, false);
        }).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public CoordSessionDTO getSession(UserAccount user, Long sessionId, boolean includeMyGhosts) {
        CoordinationSession s = loadSession(sessionId);
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access to this session.");
        }
        return toSessionDto(s, user, includeMyGhosts);
    }

    @Override
    @Transactional
    public void joinSession(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("Session is not open.");
        }
        CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user)
                .orElseThrow(() -> new BadRequestException("You were not invited."));
        if (p.getStatus() != CoordinationParticipantStatus.INVITED) {
            throw new BadRequestException("Invalid invite state.");
        }
        p.setStatus(CoordinationParticipantStatus.JOINED);
        p.setJoinedAt(LocalDateTime.now());
        participantRepository.save(p);
    }

    @Override
    @Transactional
    public void declineSession(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user)
                .orElseThrow(() -> new BadRequestException("Not invited."));
        if (p.getStatus() != CoordinationParticipantStatus.INVITED) {
            throw new BadRequestException("Already responded.");
        }
        p.setStatus(CoordinationParticipantStatus.DECLINED);
        participantRepository.save(p);
    }

    @Override
    @Transactional
    public void cancelSession(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        if (!isCreator(user, s)) {
            throw new BadRequestException("Only organizer can cancel.");
        }
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("Session is not open.");
        }
        s.setStatus(CoordinationSessionStatus.CANCELLED);
        sessionRepository.save(s);
        ghostBlockRepository.deleteBySession(s);
        Map<String, Object> data = new HashMap<>();
        data.put("creatorName", dn(user));
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (!p.getUser().getId().equals(user.getId())) {
                notificationService.createAndSendNotification(p.getUser(), NotificationType.COORDINATION_CANCELLED, data);
            }
        }
    }

    @Override
    @Transactional
    public CoordinationGhostBlockResponseDTO addGhostBlock(UserAccount user, Long sessionId, CoordinationGhostBlockReqDTO dto) {
        CoordinationSession s = loadSession(sessionId);
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("Session closed.");
        }
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access.");
        }
        if (!isCreator(user, s)) {
            CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user).orElse(null);
            if (p == null || p.getStatus() != CoordinationParticipantStatus.JOINED) {
                throw new BadRequestException("Join session first.");
            }
        }
        if (dto.getEndTime() == null || !dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BadRequestException("Invalid block times.");
        }
        CoordinationGhostBlock g = CoordinationGhostBlock.builder()
                .userAccount(user)
                .session(s)
                .date(dto.getDate())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .build();
        g = ghostBlockRepository.save(g);
        return CoordinationGhostBlockResponseDTO.builder()
                .id(g.getId())
                .date(g.getDate())
                .startTime(g.getStartTime())
                .endTime(g.getEndTime())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CoordinationGhostBlockResponseDTO> listMyGhostBlocks(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access.");
        }
        return ghostBlockRepository.findBySessionAndUserAccount(s, user).stream()
                .map(g -> CoordinationGhostBlockResponseDTO.builder()
                        .id(g.getId())
                        .date(g.getDate())
                        .startTime(g.getStartTime())
                        .endTime(g.getEndTime())
                        .build())
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void removeGhostBlock(UserAccount user, Long sessionId, Long blockId) {
        CoordinationSession s = loadSession(sessionId);
        CoordinationGhostBlock g = ghostBlockRepository.findById(blockId)
                .orElseThrow(() -> new EntityNotFoundException("CoordinationGhostBlock", blockId));
        if (!g.getSession().getId().equals(s.getId()) || !g.getUserAccount().getId().equals(user.getId())) {
            throw new BadRequestException("Invalid block.");
        }
        ghostBlockRepository.delete(g);
    }

    @Override
    @Transactional(readOnly = true)
    public OvResponseDTO computeOverlay(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access.");
        }
        if (!isCreator(user, s)) {
            CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user).orElse(null);
            if (p == null || p.getStatus() != CoordinationParticipantStatus.JOINED) {
                throw new BadRequestException("Join session to see overlay.");
            }
        }
        List<Long> userIds = new ArrayList<>();
        userIds.add(s.getCreator().getId());
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() == CoordinationParticipantStatus.JOINED) {
                userIds.add(p.getUser().getId());
            }
        }
        List<OvDayDTO> days = new ArrayList<>();
        for (LocalDate d = s.getDateRangeStart(); !d.isAfter(s.getDateRangeEnd()); d = d.plusDays(1)) {
            List<OvSlotDTO> slots = new ArrayList<>();
            LocalTime t = DAY_START;
            while (t.isBefore(DAY_END)) {
                LocalTime slotEnd = t.plusMinutes(SLOT_MINUTES);
                if (slotEnd.isAfter(DAY_END)) {
                    break;
                }
                List<SlConflictDTO> conflicts = new ArrayList<>();
                boolean anyFixed = false;
                boolean anyFlex = false;
                for (Long uid : userIds) {
                    String w = worstOverlap(uid, s, d, t, slotEnd);
                    if ("FIXED".equals(w)) {
                        anyFixed = true;
                        conflicts.add(SlConflictDTO.builder().userId(uid).priority("FIXED").build());
                    } else if ("FLEXIBLE".equals(w)) {
                        anyFlex = true;
                        conflicts.add(SlConflictDTO.builder().userId(uid).priority("FLEXIBLE").build());
                    }
                }
                String st;
                if (anyFixed) {
                    st = OverlaySlotStatus.BUSY.name();
                } else if (anyFlex) {
                    st = OverlaySlotStatus.FLEXIBLE.name();
                } else {
                    st = OverlaySlotStatus.FREE.name();
                }
                slots.add(OvSlotDTO.builder()
                        .startTime(t)
                        .endTime(slotEnd)
                        .status(st)
                        .conflictCount(conflicts.size())
                        .conflicts(conflicts)
                        .build());
                t = slotEnd;
            }
            days.add(OvDayDTO.builder().date(d).slots(slots).build());
        }
        return OvResponseDTO.builder().days(days).build();
    }

    private String worstOverlap(Long userId, CoordinationSession session, LocalDate d, LocalTime slotStart, LocalTime slotEnd) {
        boolean fixed = false;
        boolean flex = false;
        for (BusySeg seg : busySegments(userId, session, d)) {
            if (seg.start.isBefore(slotEnd) && slotStart.isBefore(seg.end)) {
                if ("FIXED".equals(seg.priority)) {
                    fixed = true;
                } else {
                    flex = true;
                }
            }
        }
        if (fixed) {
            return "FIXED";
        }
        if (flex) {
            return "FLEXIBLE";
        }
        return null;
    }

    private List<BusySeg> busySegments(Long userId, CoordinationSession session, LocalDate d) {
        List<BusySeg> out = new ArrayList<>();
        UserAccount ua = userAccountRepository.findById(userId).orElseThrow();
        clientProfileRepository.findByUserAccountId(userId).ifPresent(cp ->
                appointmentService.getClientAppointmentsByDateRange(cp, d, d, AppointmentStatus.CONFIRMED)
                        .forEach(a -> out.add(new BusySeg(a.getStartTime(), a.getEndTime(), "FIXED"))));
        appointmentService.getAppointmentsForLinkedUser(ua, d, d).forEach(ap ->
                out.add(new BusySeg(ap.getStartTime(), ap.getEndTime(), "FIXED")));
        for (ClientAgendaEventDTO e : personalEventService.buildAgendaEvents(userId, d, d)) {
            if ("CUSTOM_EVENT".equals(e.getType())) {
                String pr = e.getPriority() != null ? e.getPriority() : "FIXED";
                out.add(new BusySeg(e.getStartTime(), e.getEndTime(), pr));
            }
        }
        for (CoordinationGhostBlock g : ghostBlockRepository.findBySession(session)) {
            if (g.getUserAccount().getId().equals(userId) && g.getDate().equals(d)) {
                out.add(new BusySeg(g.getStartTime(), g.getEndTime(), "FIXED"));
            }
        }
        return out;
    }

    private record BusySeg(LocalTime start, LocalTime end, String priority) {}

    @Override
    @Transactional
    public GroupProposalViewDTO createProposal(UserAccount user, Long sessionId, CoordinationProposalRequestDTO dto) {
        CoordinationSession s = loadSession(sessionId);
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("Session closed.");
        }
        if (proposalRepository.countBySession(s) >= MAX_PROPOSALS) {
            throw new BadRequestException("Max proposals reached.");
        }
        long joined = participantRepository.countBySessionAndStatus(s, CoordinationParticipantStatus.JOINED);
        if (joined < 1) {
            throw new BadRequestException("At least one invited friend must join first.");
        }
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access.");
        }
        if (!isCreator(user, s)) {
            CoordinationParticipant p = participantRepository.findBySessionAndUser(s, user).orElse(null);
            if (p == null || p.getStatus() != CoordinationParticipantStatus.JOINED) {
                throw new BadRequestException("Join session to propose.");
            }
        }
        if (dto.getEndTime() == null || !dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BadRequestException("Invalid proposal times.");
        }
        GroupProposal prop = GroupProposal.builder()
                .session(s)
                .proposedBy(user)
                .date(dto.getDate())
                .startTime(dto.getStartTime())
                .endTime(dto.getEndTime())
                .message(dto.getMessage())
                .status(GroupProposalStatus.PENDING)
                .build();
        prop = proposalRepository.save(prop);
        voteRepository.save(CoordinationProposalVote.builder()
                .proposal(prop)
                .user(user)
                .vote(CoordinationVoteType.ACCEPTED)
                .respondedAt(LocalDateTime.now())
                .build());
        notifyProposal(s, user, prop, NotificationType.COORDINATION_PROPOSAL);
        return toProposalDto(prop);
    }

    private void notifyProposal(CoordinationSession s, UserAccount proposer, GroupProposal prop, NotificationType type) {
        Map<String, Object> data = new HashMap<>();
        data.put("sessionId", s.getId());
        data.put("proposalId", prop.getId());
        data.put("proposerName", dn(proposer));
        Set<Long> notified = new HashSet<>();
        notified.add(proposer.getId());
        if (!s.getCreator().getId().equals(proposer.getId())) {
            notificationService.createAndSendNotification(s.getCreator(), type, data);
            notified.add(s.getCreator().getId());
        }
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() == CoordinationParticipantStatus.JOINED && !notified.contains(p.getUser().getId())) {
                notificationService.createAndSendNotification(p.getUser(), type, data);
                notified.add(p.getUser().getId());
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupProposalViewDTO> listProposals(UserAccount user, Long sessionId) {
        CoordinationSession s = loadSession(sessionId);
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access.");
        }
        return proposalRepository.findBySessionOrderByCreatedAtDesc(s).stream()
                .map(this::toProposalDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void respondToProposal(UserAccount user, Long proposalId, CoordinationProposalRespondDTO dto) {
        GroupProposal prop = proposalRepository.findById(proposalId)
                .orElseThrow(() -> new EntityNotFoundException("GroupProposal", proposalId));
        if (prop.getStatus() != GroupProposalStatus.PENDING) {
            throw new BadRequestException("Proposal is not pending.");
        }
        CoordinationSession s = prop.getSession();
        expireIfNeeded(s);
        if (s.getStatus() != CoordinationSessionStatus.OPEN) {
            throw new BadRequestException("Session closed.");
        }
        if (!canAccess(user, s)) {
            throw new BadRequestException("No access.");
        }
        if (prop.getProposedBy().getId().equals(user.getId())) {
            throw new BadRequestException("Proposer already accepted.");
        }
        if (voteRepository.findByProposalAndUser(prop, user).isPresent()) {
            throw new BadRequestException("Already responded.");
        }

        if (dto.getCounterDate() != null && dto.getCounterStartTime() != null && dto.getCounterEndTime() != null) {
            if (!dto.getCounterEndTime().isAfter(dto.getCounterStartTime())) {
                throw new BadRequestException("Invalid counter times.");
            }
            if (proposalRepository.countBySession(s) >= MAX_PROPOSALS) {
                throw new BadRequestException("Max proposals reached.");
            }
            prop.setStatus(GroupProposalStatus.SUPERSEDED);
            proposalRepository.save(prop);
            GroupProposal np = GroupProposal.builder()
                    .session(s)
                    .proposedBy(user)
                    .date(dto.getCounterDate())
                    .startTime(dto.getCounterStartTime())
                    .endTime(dto.getCounterEndTime())
                    .message(null)
                    .status(GroupProposalStatus.PENDING)
                    .build();
            np = proposalRepository.save(np);
            voteRepository.save(CoordinationProposalVote.builder()
                    .proposal(np)
                    .user(user)
                    .vote(CoordinationVoteType.ACCEPTED)
                    .respondedAt(LocalDateTime.now())
                    .build());
            notifyProposal(s, user, np, NotificationType.COORDINATION_COUNTER);
            return;
        }

        if (dto.getResponse() == CoordinationVoteType.REJECTED) {
            voteRepository.save(CoordinationProposalVote.builder()
                    .proposal(prop)
                    .user(user)
                    .vote(CoordinationVoteType.REJECTED)
                    .respondedAt(LocalDateTime.now())
                    .build());
            prop.setStatus(GroupProposalStatus.REJECTED);
            proposalRepository.save(prop);
            return;
        }

        if (dto.getResponse() == CoordinationVoteType.MOVE_FLEXIBLE) {
            if (dto.getFlexibleEventId() == null) {
                throw new BadRequestException("flexibleEventId required.");
            }
            PersonalEvent pe = personalEventService.getEntityForUser(dto.getFlexibleEventId(), user.getId());
            if (pe.getPriority() != PersonalEventPriority.FLEXIBLE) {
                throw new BadRequestException("Event is not flexible.");
            }
            voteRepository.save(CoordinationProposalVote.builder()
                    .proposal(prop)
                    .user(user)
                    .vote(CoordinationVoteType.MOVE_FLEXIBLE)
                    .flexibleEvent(pe)
                    .respondedAt(LocalDateTime.now())
                    .build());
        } else if (dto.getResponse() == CoordinationVoteType.ACCEPTED) {
            voteRepository.save(CoordinationProposalVote.builder()
                    .proposal(prop)
                    .user(user)
                    .vote(CoordinationVoteType.ACCEPTED)
                    .respondedAt(LocalDateTime.now())
                    .build());
        } else {
            throw new BadRequestException("Invalid response.");
        }

        tryResolveProposal(prop);
    }

    private void tryResolveProposal(GroupProposal prop) {
        CoordinationSession s = prop.getSession();
        Set<Long> need = requiredVoters(s, prop);
        List<CoordinationProposalVote> votes = voteRepository.findByProposal(prop);
        Set<Long> ok = new HashSet<>();
        for (CoordinationProposalVote v : votes) {
            if (v.getVote() == CoordinationVoteType.ACCEPTED || v.getVote() == CoordinationVoteType.MOVE_FLEXIBLE) {
                ok.add(v.getUser().getId());
            }
        }
        if (ok.containsAll(need)) {
            finalizeProposal(prop);
        }
    }

    private Set<Long> requiredVoters(CoordinationSession s, GroupProposal prop) {
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(s.getCreator().getId());
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() == CoordinationParticipantStatus.JOINED) {
                ids.add(p.getUser().getId());
            }
        }
        ids.remove(prop.getProposedBy().getId());
        return ids;
    }

    private void finalizeProposal(GroupProposal prop) {
        CoordinationSession s = prop.getSession();
        for (CoordinationProposalVote v : voteRepository.findByProposal(prop)) {
            if (v.getVote() == CoordinationVoteType.MOVE_FLEXIBLE && v.getFlexibleEvent() != null) {
                personalEventService.delete(v.getUser().getId(), v.getFlexibleEvent().getId());
            }
        }
        String title = s.getTitle() != null && !s.getTitle().isBlank() ? s.getTitle() : "Group event";
        GroupEvent ge = GroupEvent.builder()
                .session(s)
                .proposal(prop)
                .title(title)
                .date(prop.getDate())
                .startTime(prop.getStartTime())
                .endTime(prop.getEndTime())
                .build();
        ge = groupEventRepository.save(ge);
        prop.setStatus(GroupProposalStatus.ACCEPTED);
        proposalRepository.save(prop);

        List<String> names = new ArrayList<>();
        names.add(dn(s.getCreator()));
        for (CoordinationParticipant p : participantRepository.findBySession(s)) {
            if (p.getStatus() == CoordinationParticipantStatus.JOINED) {
                names.add(dn(p.getUser()));
            }
        }
        String notes = "Group event with " + String.join(", ", names);

        Set<Long> recipients = new LinkedHashSet<>();
        recipients.add(s.getCreator().getId());
        participantRepository.findBySession(s).stream()
                .filter(p -> p.getStatus() == CoordinationParticipantStatus.JOINED)
                .forEach(p -> recipients.add(p.getUser().getId()));

        for (Long uid : recipients) {
            PersonalEventRequestDTO req = PersonalEventRequestDTO.builder()
                    .title(title)
                    .date(prop.getDate())
                    .startTime(prop.getStartTime())
                    .endTime(prop.getEndTime())
                    .priority(PersonalEventPriority.FIXED)
                    .recurrence(PersonalEventRecurrence.NONE)
                    .notes(notes)
                    .groupEventId(ge.getId())
                    .build();
            personalEventService.create(uid, req);
        }

        s.setStatus(CoordinationSessionStatus.RESOLVED);
        sessionRepository.save(s);
        ghostBlockRepository.deleteBySession(s);

        Map<String, Object> data = new HashMap<>();
        data.put("sessionId", s.getId());
        for (Long uid : recipients) {
            UserAccount u = userAccountRepository.findById(uid).orElseThrow();
            notificationService.createAndSendNotification(u, NotificationType.COORDINATION_CONFIRMED, data);
        }
    }

    private CoordSessionDTO toSessionDto(CoordinationSession s, UserAccount viewer, boolean includeMyGhosts) {
        List<CoordParticipantDTO> parts = participantRepository.findBySession(s).stream()
                .map(p -> CoordParticipantDTO.builder()
                        .userId(p.getUser().getId())
                        .userName(dn(p.getUser()))
                        .status(p.getStatus().name())
                        .joinedAt(p.getJoinedAt())
                        .build())
                .collect(Collectors.toList());
        List<CoordinationGhostBlockResponseDTO> ghosts = includeMyGhosts
                ? listMyGhostBlocks(viewer, s.getId())
                : null;
        return CoordSessionDTO.builder()
                .id(s.getId())
                .creatorId(s.getCreator().getId())
                .creatorName(dn(s.getCreator()))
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

    private GroupProposalViewDTO toProposalDto(GroupProposal p) {
        List<ProposalVoteViewDTO> rv = voteRepository.findByProposal(p).stream()
                .map(v -> ProposalVoteViewDTO.builder()
                        .userId(v.getUser().getId())
                        .userName(dn(v.getUser()))
                        .response(v.getVote().name())
                        .build())
                .collect(Collectors.toList());
        return GroupProposalViewDTO.builder()
                .id(p.getId())
                .proposedById(p.getProposedBy().getId())
                .proposedByName(dn(p.getProposedBy()))
                .date(p.getDate())
                .startTime(p.getStartTime())
                .endTime(p.getEndTime())
                .message(p.getMessage())
                .status(p.getStatus().name())
                .responses(rv)
                .createdAt(p.getCreatedAt())
                .build();
    }
}
'''
p.parent.mkdir(parents=True, exist_ok=True)
p.write_text(SRC, encoding='utf-8')
print('Wrote', p, 'bytes', p.stat().st_size)
