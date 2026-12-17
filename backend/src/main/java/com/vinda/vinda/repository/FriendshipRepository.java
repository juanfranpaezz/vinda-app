package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Friendship;
import com.vinda.vinda.model.enums.FriendshipStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    Optional<Friendship> findByUserA_IdAndUserB_Id(Long userAId, Long userBId);

    @Query("SELECT COUNT(f) FROM Friendship f WHERE f.requestedBy.id = :uid AND f.createdAt >= :since")
    long countFriendshipsCreatedByUserSince(@Param("uid") Long userId, @Param("since") LocalDateTime since);

    @EntityGraph(attributePaths = {"userA", "userB", "requestedBy"})
    @Query("SELECT f FROM Friendship f WHERE (f.userA.id = :uid OR f.userB.id = :uid) AND f.status = :status")
    List<Friendship> findByUserInvolvedAndStatus(@Param("uid") Long userId, @Param("status") FriendshipStatus status);

    @Query("SELECT f FROM Friendship f WHERE f.status = :st AND f.requestedBy.id <> :uid AND (f.userA.id = :uid OR f.userB.id = :uid)")
    List<Friendship> findIncomingPending(@Param("uid") Long uid, @Param("st") FriendshipStatus st);

    @Query("SELECT f FROM Friendship f WHERE f.status = :st AND f.requestedBy.id = :uid AND (f.userA.id = :uid OR f.userB.id = :uid)")
    List<Friendship> findOutgoingPending(@Param("uid") Long uid, @Param("st") FriendshipStatus st);

    @Query("SELECT COUNT(f) FROM Friendship f WHERE f.status = :st AND f.requestedBy.id <> :uid AND (f.userA.id = :uid OR f.userB.id = :uid)")
    long countIncomingPending(@Param("uid") Long uid, @Param("st") FriendshipStatus st);

    @Query("""
            SELECT f FROM Friendship f
            WHERE f.status = :accepted
            AND ((f.userA.id = :u1 AND f.userB.id = :u2) OR (f.userA.id = :u2 AND f.userB.id = :u1))
            """)
    Optional<Friendship> findAcceptedBetween(
            @Param("u1") Long userId1,
            @Param("u2") Long userId2,
            @Param("accepted") FriendshipStatus accepted);

    /**
     * Batch-load all accepted friendships between a creator and multiple friends.
     * Used in createSession() to avoid N+1 (one query per friend → one query total).
     */
    @EntityGraph(attributePaths = {"userA", "userB", "requestedBy"})
    @Query("""
            SELECT f FROM Friendship f
            WHERE f.status = :accepted
            AND (
                (f.userA.id = :creatorId AND f.userB.id IN :friendIds)
                OR (f.userB.id = :creatorId AND f.userA.id IN :friendIds)
            )
            """)
    List<Friendship> findAcceptedBetweenAll(
            @Param("creatorId") Long creatorId,
            @Param("friendIds") java.util.Collection<Long> friendIds,
            @Param("accepted") FriendshipStatus accepted);
}
