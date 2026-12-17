package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OwnerReportExportServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @InjectMocks
    private OwnerReportExportService service;

    @Test
    void buildAppointmentsCsv_containsHeaderAndRow() {
        ProfessionalProfile prof = ProfessionalProfile.builder().id(1L).fullName("Dr. López").build();
        Service svc = Service.builder().name("Consulta").build();
        Appointment a = Appointment.builder()
                .id(10L)
                .date(LocalDate.of(2025, 3, 15))
                .startTime(LocalTime.of(10, 30))
                .status(AppointmentStatus.COMPLETED)
                .paidAmount(new BigDecimal("1500.00"))
                .clientName("María García")
                .professional(prof)
                .service(svc)
                .build();

        when(appointmentRepository.findForOwnerReportExport(
                eq(99L),
                eq(LocalDate.of(2025, 3, 1)),
                eq(LocalDate.of(2025, 3, 31)),
                eq(null),
                eq(null)))
                .thenReturn(List.of(a));

        byte[] csv = service.buildAppointmentsCsv(99L,
                LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31), null, null);

        assertThat(csv.length).isGreaterThan(3);
        String text = new String(csv, 3, csv.length - 3, java.nio.charset.StandardCharsets.UTF_8);
        assertThat(text).contains("fecha,hora,cliente,servicio,profesional,estado,monto");
        assertThat(text).contains("2025-03-15");
        assertThat(text).contains("10:30");
        assertThat(text).contains("María García");
        assertThat(text).contains("Consulta");
        assertThat(text).contains("Dr. López");
        assertThat(text).contains("Completado");
        assertThat(text).contains("1500");
    }

    @Test
    void resolveClientLabel_usesAppointmentClients() {
        ClientProfile cp = ClientProfile.builder().id(2L).fullName("Ana").build();
        AppointmentClient ac = AppointmentClient.builder().client(cp).build();
        Appointment a = Appointment.builder()
                .appointmentClients(List.of(ac))
                .build();
        assertThat(OwnerReportExportService.resolveClientLabel(a)).isEqualTo("Ana");
    }

    @Test
    void escapeCsv_quotesCommas() {
        assertThat(OwnerReportExportService.escapeCsv("a,b")).isEqualTo("\"a,b\"");
    }

    @Test
    void validateRange_rejectsInverted() {
        assertThatThrownBy(() -> service.buildAppointmentsCsv(1L,
                LocalDate.of(2025, 5, 10), LocalDate.of(2025, 5, 1), null, null))
                .isInstanceOf(BadRequestException.class);
    }
}
