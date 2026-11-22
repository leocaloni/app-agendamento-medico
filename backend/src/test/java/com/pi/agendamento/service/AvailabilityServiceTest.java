package com.pi.agendamento.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.pi.agendamento.dto.response.TimeSlotResponse;
import com.pi.agendamento.entity.Appointment;
import com.pi.agendamento.entity.Doctor;
import com.pi.agendamento.entity.Specialty;
import com.pi.agendamento.enums.AppointmentStatus;
import com.pi.agendamento.enums.AppointmentType;
import com.pi.agendamento.exception.BusinessException;
import com.pi.agendamento.repository.AppointmentRepository;
import com.pi.agendamento.repository.DoctorRepository;

@ExtendWith(MockitoExtension.class)
@DisplayName("AvailabilityService - grade de horarios livres")
class AvailabilityServiceTest {

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    @InjectMocks
    private AvailabilityService availabilityService;

    private Doctor doctor;
    private Specialty specialty;
    // data futura para nenhum horario ser descartado por ja ter passado
    private final LocalDate day = LocalDate.now(AvailabilityService.CLINIC_ZONE).plusDays(10);

    @BeforeEach
    void setUp() {
        specialty = TestData.specialty();
        doctor = TestData.doctor(specialty, null);
    }

    @Test
    @DisplayName("gera um horario a cada duracao da consulta dentro do expediente")
    void generatesSlotsInsideWorkingHours() {
        List<TimeSlotResponse> slots =
                availabilityService.slotsFor(doctor, day, day, AppointmentType.PRIMEIRA_CONSULTA);

        // 08:00 as 12:00 com consulta de 60 min
        assertThat(slots).extracting(TimeSlotResponse::startAt)
                .containsExactly(at(8, 0), at(9, 0), at(10, 0), at(11, 0));
    }

    @Test
    @DisplayName("retorno usa a duracao de retorno do medico")
    void returnUsesReturnDuration() {
        List<TimeSlotResponse> slots =
                availabilityService.slotsFor(doctor, day, day, AppointmentType.RETORNO);

        // 4 horas com retorno de 30 min
        assertThat(slots).hasSize(8);
        assertThat(slots.get(0).endAt()).isEqualTo(at(8, 30));
    }

    @Test
    @DisplayName("nao gera horario que terminaria depois do fim do expediente")
    void skipsSlotThatDoesNotFit() {
        doctor.setWorkEndTime(LocalTime.of(10, 30));

        List<TimeSlotResponse> slots =
                availabilityService.slotsFor(doctor, day, day, AppointmentType.PRIMEIRA_CONSULTA);

        // 10:00 terminaria 11:00, depois das 10:30
        assertThat(slots).extracting(TimeSlotResponse::startAt)
                .containsExactly(at(8, 0), at(9, 0));
    }

    @Test
    @DisplayName("nao gera horarios em dia que o medico nao atende")
    void noSlotsOnDayOff() {
        DayOfWeek otherDay = day.getDayOfWeek().plus(1);
        doctor.setWorkDays(EnumSet.of(otherDay));

        List<TimeSlotResponse> slots =
                availabilityService.slotsFor(doctor, day, day, AppointmentType.PRIMEIRA_CONSULTA);

        assertThat(slots).isEmpty();
    }

    @Test
    @DisplayName("remove o horario que ja tem consulta marcada")
    void removesTakenSlot() {
        Appointment taken = TestData.appointment(TestData.patient(), doctor, specialty,
                at(9, 0), AppointmentStatus.SCHEDULED);
        when(appointmentRepository.findActiveInRange(eq(doctor.getId()), any(), any()))
                .thenReturn(List.of(taken));

        List<TimeSlotResponse> slots =
                availabilityService.slotsFor(doctor, day, day, AppointmentType.PRIMEIRA_CONSULTA);

        assertThat(slots).extracting(TimeSlotResponse::startAt)
                .containsExactly(at(8, 0), at(10, 0), at(11, 0));
    }

    @Test
    @DisplayName("aceita intervalo de exatamente 60 dias (valor-limite)")
    void acceptsSixtyDays() {
        List<TimeSlotResponse> slots = availabilityService.slotsFor(
                doctor, day, day.plusDays(59), AppointmentType.PRIMEIRA_CONSULTA);

        assertThat(slots).hasSize(60 * 4);
    }

    @Test
    @DisplayName("recusa intervalo de 61 dias (valor-limite)")
    void rejectsSixtyOneDays() {
        assertThatThrownBy(() -> availabilityService.slotsFor(
                doctor, day, day.plusDays(60), AppointmentType.PRIMEIRA_CONSULTA))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("60 dias");
    }

    @Test
    @DisplayName("recusa data inicial depois da data final")
    void rejectsInvertedRange() {
        assertThatThrownBy(() -> availabilityService.slotsFor(
                doctor, day.plusDays(1), day, AppointmentType.PRIMEIRA_CONSULTA))
                .isInstanceOf(BusinessException.class);
    }

    private Instant at(int hour, int minute) {
        return ZonedDateTime.of(day, LocalTime.of(hour, minute), AvailabilityService.CLINIC_ZONE).toInstant();
    }
}
