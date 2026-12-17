package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.PersonalEvent;
import com.vinda.vinda.model.entity.PersonalEventReminderSent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface PersonalEventReminderSentRepository extends JpaRepository<PersonalEventReminderSent, Long> {

    Optional<PersonalEventReminderSent> findByPersonalEventAndOccurrenceDate(PersonalEvent personalEvent, LocalDate occurrenceDate);
}
