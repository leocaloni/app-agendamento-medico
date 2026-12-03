package com.pi.agendamento.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;

import com.pi.agendamento.config.CurrentUserProvider;
import com.pi.agendamento.dto.request.CreateAppointmentRequest;
import com.pi.agendamento.dto.response.AppointmentResponse;
import com.pi.agendamento.dto.response.TimeSlotResponse;
import com.pi.agendamento.entity.Appointment;
import com.pi.agendamento.entity.Doctor;
import com.pi.agendamento.entity.HealthPlan;
import com.pi.agendamento.entity.Specialty;
import com.pi.agendamento.entity.User;
import com.pi.agendamento.enums.AppointmentStatus;
import com.pi.agendamento.enums.AppointmentType;
import com.pi.agendamento.enums.PaymentType;
import com.pi.agendamento.enums.Role;
import com.pi.agendamento.exception.BusinessException;
import com.pi.agendamento.exception.ConflictException;
import com.pi.agendamento.repository.AppointmentRepository;
import com.pi.agendamento.repository.DoctorRepository;
import com.pi.agendamento.repository.HealthPlanRepository;
import com.pi.agendamento.repository.SpecialtyRepository;
import com.pi.agendamento.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
// o cenario feliz eh montado para todos os testes; os que falham cedo nao usam todos os stubs
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AppointmentService - agendamento e ciclo de vida da consulta")
class AppointmentServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private SpecialtyRepository specialtyRepository;
    @Mock
    private HealthPlanRepository healthPlanRepository;
    @Mock
    private AvailabilityService availabilityService;
    @Mock
    private CurrentUserProvider currentUserProvider;

    private AppointmentService appointmentService;

    private User patient;
    private Specialty specialty;
    private HealthPlan unimed;
    private Doctor doctor;
    private Instant startAt;

    @BeforeEach
    void setUp() {
        appointmentService = new AppointmentService(appointmentRepository, doctorRepository, userRepository,
                specialtyRepository, healthPlanRepository, availabilityService, currentUserProvider);

        patient = TestData.patient();
        specialty = TestData.specialty();
        unimed = TestData.healthPlan("Unimed");
        doctor = TestData.doctor(specialty, unimed);
        startAt = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

        loggedInAs(patient);
        when(userRepository.findById(patient.getId())).thenReturn(Optional.of(patient));
        when(doctorRepository.findByIdWithDetails(doctor.getId())).thenReturn(Optional.of(doctor));
        when(specialtyRepository.findById(specialty.getId())).thenReturn(Optional.of(specialty));
        when(healthPlanRepository.findById(unimed.getId())).thenReturn(Optional.of(unimed));
        when(availabilityService.slotsFor(eq(doctor), any(), any(), any()))
                .thenReturn(List.of(new TimeSlotResponse(startAt, startAt.plus(Duration.ofMinutes(60)))));
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).then(returnsFirstArg());
    }

    @Nested
    @DisplayName("ao agendar")
    class Create {

        @Test
        @DisplayName("consulta particular fica agendada com o preco do medico")
        void privateAppointment() {
            AppointmentResponse response = appointmentService.create(request(PaymentType.PARTICULAR, null));

            assertThat(response.status()).isEqualTo(AppointmentStatus.SCHEDULED);
            assertThat(response.endAt()).isEqualTo(startAt.plus(Duration.ofMinutes(60)));
            assertThat(response.price()).isEqualByComparingTo(new BigDecimal("350.00"));
            assertThat(response.healthPlan()).isNull();
        }

        @Test
        @DisplayName("consulta por convenio guarda o convenio e fica sem preco")
        void healthPlanAppointment() {
            AppointmentResponse response = appointmentService.create(request(PaymentType.CONVENIO, unimed.getId()));

            assertThat(response.healthPlan().id()).isEqualTo(unimed.getId());
            assertThat(response.price()).isNull();
        }

        @Test
        @DisplayName("preco copiado nao muda quando o medico altera o valor depois")
        void priceIsSnapshot() {
            AppointmentResponse response = appointmentService.create(request(PaymentType.PARTICULAR, null));
            doctor.setConsultationPrice(new BigDecimal("999.00"));

            assertThat(response.price()).isEqualByComparingTo(new BigDecimal("350.00"));
        }

        @Test
        @DisplayName("recusa convenio em consulta particular")
        void rejectsPlanOnPrivate() {
            assertRejected(request(PaymentType.PARTICULAR, unimed.getId()), BusinessException.class,
                    "PARTICULAR nao aceita");
        }

        @Test
        @DisplayName("recusa consulta por convenio sem informar o convenio")
        void rejectsPlanMissing() {
            assertRejected(request(PaymentType.CONVENIO, null), BusinessException.class, "exige healthPlanId");
        }

        @Test
        @DisplayName("recusa convenio que o medico nao aceita")
        void rejectsPlanNotAccepted() {
            HealthPlan amil = TestData.healthPlan("Amil");
            when(healthPlanRepository.findById(amil.getId())).thenReturn(Optional.of(amil));

            assertRejected(request(PaymentType.CONVENIO, amil.getId()), BusinessException.class, "nao aceita este convenio");
        }

        @Test
        @DisplayName("recusa especialidade que o medico nao atende")
        void rejectsSpecialtyNotServed() {
            Specialty dermatologia = TestData.specialty();
            when(specialtyRepository.findById(dermatologia.getId())).thenReturn(Optional.of(dermatologia));
            CreateAppointmentRequest request = new CreateAppointmentRequest(doctor.getId(), dermatologia.getId(),
                    AppointmentType.PRIMEIRA_CONSULTA, PaymentType.PARTICULAR, null, startAt, null, null);

            assertRejected(request, BusinessException.class, "nao atende esta especialidade");
        }

        @Test
        @DisplayName("recusa horario no passado")
        void rejectsPastTime() {
            startAt = Instant.now().minus(1, ChronoUnit.HOURS);

            assertRejected(request(PaymentType.PARTICULAR, null), BusinessException.class, "horario futuro");
        }

        @Test
        @DisplayName("devolve conflito quando o medico ja tem consulta no horario")
        void rejectsDoctorOverlap() {
            when(appointmentRepository.existsDoctorOverlap(eq(doctor.getId()), any(), any())).thenReturn(true);

            assertRejected(request(PaymentType.PARTICULAR, null), ConflictException.class, "outra consulta do medico");
        }

        @Test
        @DisplayName("devolve conflito quando o paciente ja tem consulta no horario")
        void rejectsPatientOverlap() {
            when(appointmentRepository.existsPatientOverlap(eq(patient.getId()), any(), any())).thenReturn(true);

            assertRejected(request(PaymentType.PARTICULAR, null), ConflictException.class, "Voce ja tem outra consulta");
        }

        @Test
        @DisplayName("recusa horario fora da grade do medico")
        void rejectsSlotOutsideSchedule() {
            when(availabilityService.slotsFor(eq(doctor), any(), any(), any())).thenReturn(List.of());

            assertRejected(request(PaymentType.PARTICULAR, null), BusinessException.class, "Horario indisponivel");
        }

        @Test
        @DisplayName("devolve conflito quando outro paciente reserva o horario ao mesmo tempo")
        void translatesDatabaseRaceToConflict() {
            when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                    .thenThrow(new DataIntegrityViolationException("no_overlapping_appointments"));

            assertThatThrownBy(() -> appointmentService.create(request(PaymentType.PARTICULAR, null)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("acabou de ser reservado");
        }

        @Test
        @DisplayName("recusa retorno sem consulta de origem")
        void rejectsReturnWithoutParent() {
            CreateAppointmentRequest request = new CreateAppointmentRequest(doctor.getId(), specialty.getId(),
                    AppointmentType.RETORNO, PaymentType.PARTICULAR, null, startAt, null, null);

            assertRejected(request, BusinessException.class, "Retorno exige parentAppointmentId");
        }

        @Test
        @DisplayName("recusa retorno de consulta que ainda nao foi concluida")
        void rejectsReturnOfUnfinishedAppointment() {
            Appointment parent = TestData.appointment(patient, doctor, specialty,
                    startAt.minus(10, ChronoUnit.DAYS), AppointmentStatus.SCHEDULED);
            when(appointmentRepository.findById(parent.getId())).thenReturn(Optional.of(parent));
            CreateAppointmentRequest request = new CreateAppointmentRequest(doctor.getId(), specialty.getId(),
                    AppointmentType.RETORNO, PaymentType.PARTICULAR, null, startAt, null, parent.getId());

            assertRejected(request, BusinessException.class, "precisa estar concluida");
        }

        private void assertRejected(CreateAppointmentRequest request, Class<? extends Throwable> type, String message) {
            assertThatThrownBy(() -> appointmentService.create(request))
                    .isInstanceOf(type)
                    .hasMessageContaining(message);
            verify(appointmentRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("ao cancelar, concluir ou consultar")
    class Lifecycle {

        @Test
        @DisplayName("paciente cancela com mais de 24h de antecedencia")
        void patientCancelsInAdvance() {
            Appointment appointment = existing(Instant.now().plus(2, ChronoUnit.DAYS), AppointmentStatus.SCHEDULED);

            AppointmentResponse response = appointmentService.cancel(appointment.getId(), "Imprevisto");

            assertThat(response.status()).isEqualTo(AppointmentStatus.CANCELLED);
            assertThat(response.cancellationReason()).isEqualTo("Imprevisto");
        }

        @Test
        @DisplayName("paciente cancela com menos de 24h de antecedencia")
        void patientCanCancelLate() {
            Appointment appointment = existing(Instant.now().plus(23, ChronoUnit.HOURS), AppointmentStatus.SCHEDULED);

            AppointmentResponse response = appointmentService.cancel(appointment.getId(), null);

            assertThat(response.status()).isEqualTo(AppointmentStatus.CANCELLED);
        }

        @Test
        @DisplayName("paciente nao cancela consulta cujo horario ja passou")
        void patientCannotCancelPastAppointment() {
            Appointment appointment = existing(Instant.now().minus(1, ChronoUnit.HOURS), AppointmentStatus.SCHEDULED);

            assertThatThrownBy(() -> appointmentService.cancel(appointment.getId(), null))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("apos o horario agendado");
            assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.SCHEDULED);
        }

        @Test
        @DisplayName("medico cancela mesmo com menos de 24h")
        void doctorCancelsAnytime() {
            Appointment appointment = existing(Instant.now().plus(2, ChronoUnit.HOURS), AppointmentStatus.SCHEDULED);
            loggedInAs(doctor.getUser());

            AppointmentResponse response = appointmentService.cancel(appointment.getId(), "Emergencia");

            assertThat(response.status()).isEqualTo(AppointmentStatus.CANCELLED);
        }

        @Test
        @DisplayName("medico conclui a propria consulta")
        void doctorCompletes() {
            Appointment appointment = existing(Instant.now().minus(1, ChronoUnit.HOURS), AppointmentStatus.SCHEDULED);
            loggedInAs(doctor.getUser());

            assertThat(appointmentService.complete(appointment.getId()).status())
                    .isEqualTo(AppointmentStatus.COMPLETED);
        }

        @Test
        @DisplayName("nao conclui consulta ja cancelada")
        void cannotCompleteCancelled() {
            Appointment appointment = existing(Instant.now().minus(1, ChronoUnit.HOURS), AppointmentStatus.CANCELLED);
            loggedInAs(doctor.getUser());

            assertThatThrownBy(() -> appointmentService.complete(appointment.getId()))
                    .isInstanceOf(BusinessException.class);
        }

        @Test
        @DisplayName("outro medico nao conclui a consulta")
        void otherDoctorCannotComplete() {
            Appointment appointment = existing(Instant.now().minus(1, ChronoUnit.HOURS), AppointmentStatus.SCHEDULED);
            loggedInAs(TestData.doctor(specialty, null).getUser());

            assertThatThrownBy(() -> appointmentService.complete(appointment.getId()))
                    .isInstanceOf(AccessDeniedException.class);
            assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.SCHEDULED);
        }

        @Test
        @DisplayName("usuario que nao eh paciente nem medico nao ve a consulta")
        void strangerCannotSeeAppointment() {
            Appointment appointment = existing(startAt, AppointmentStatus.SCHEDULED);
            loggedInAs(TestData.user(Role.PATIENT, "Carla Mendes"));

            assertThatThrownBy(() -> appointmentService.getById(appointment.getId()))
                    .isInstanceOf(AccessDeniedException.class);
        }

        private Appointment existing(Instant at, AppointmentStatus status) {
            Appointment appointment = TestData.appointment(patient, doctor, specialty, at, status);
            when(appointmentRepository.findByIdWithDetails(appointment.getId())).thenReturn(Optional.of(appointment));
            return appointment;
        }
    }

    private CreateAppointmentRequest request(PaymentType paymentType, UUID healthPlanId) {
        return new CreateAppointmentRequest(doctor.getId(), specialty.getId(), AppointmentType.PRIMEIRA_CONSULTA,
                paymentType, healthPlanId, startAt, "Dor no peito", null);
    }

    private void loggedInAs(User user) {
        when(currentUserProvider.getId()).thenReturn(user.getId());
    }
}
