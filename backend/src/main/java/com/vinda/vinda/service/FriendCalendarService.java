package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.coordination.FriendCalSlotDTO;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;
import java.util.List;

public interface FriendCalendarService {

    List<FriendCalSlotDTO> getFriendCalendar(UserAccount viewer, Long friendshipId, LocalDate start, LocalDate end);
}
