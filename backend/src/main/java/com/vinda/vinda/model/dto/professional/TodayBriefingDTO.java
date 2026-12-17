package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TodayBriefingDTO {
    private LocalDate date;
    private int totalAppointments;
    private int completedCount;
    private BriefingAppointmentDTO nextAppointment;
    private List<BriefingAppointmentDTO> upcomingAppointments;
    private List<BriefingAppointmentDTO> completedAppointments;
}
