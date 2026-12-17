package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FamilyMemberRepository extends JpaRepository<FamilyMember, Long> {

    Optional<FamilyMember> findByEmail(String email);

    List<FamilyMember> findByLinkedUser(UserAccount linkedUser);

    /**
     * Busca familiares con un email dado que aún no tienen cuenta vinculada.
     * Usado en el flow de auto-vinculación al registrarse una cuenta nueva.
     */
    List<FamilyMember> findByEmailAndLinkedUserIsNull(String email);
}

