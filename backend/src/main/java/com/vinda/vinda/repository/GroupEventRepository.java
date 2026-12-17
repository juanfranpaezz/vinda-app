package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.GroupEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GroupEventRepository extends JpaRepository<GroupEvent, Long> {
}
