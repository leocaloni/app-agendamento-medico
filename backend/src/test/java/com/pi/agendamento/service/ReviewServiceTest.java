package com.pi.agendamento.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import com.pi.agendamento.config.CurrentUserProvider;
import com.pi.agendamento.dto.request.CreateReviewRequest;
import com.pi.agendamento.dto.response.DoctorRatingResponse;
import com.pi.agendamento.dto.response.RatingStats;
import com.pi.agendamento.entity.Appointment;
import com.pi.agendamento.entity.Doctor;
import com.pi.agendamento.entity.Review;
import com.pi.agendamento.entity.Specialty;
import com.pi.agendamento.entity.User;
import com.pi.agendamento.enums.AppointmentStatus;
import com.pi.agendamento.exception.BusinessException;
import com.pi.agendamento.exception.ConflictException;
import com.pi.agendamento.repository.AppointmentRepository;
import com.pi.agendamento.repository.DoctorRepository;
import com.pi.agendamento.repository.ReviewRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ReviewService - avaliacao de consultas")
class ReviewServiceTest {

    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private CurrentUserProvider currentUserProvider;

    private ReviewService reviewService;

    private User patient;
    private Doctor doctor;
    private Specialty specialty;

    @BeforeEach
    void setUp() {
        reviewService = new ReviewService(reviewRepository, appointmentRepository, doctorRepository, currentUserProvider);
        patient = TestData.patient();
        specialty = TestData.specialty();
        doctor = TestData.doctor(specialty, null);
        when(currentUserProvider.getId()).thenReturn(patient.getId());
        when(reviewRepository.saveAndFlush(any(Review.class))).then(returnsFirstArg());
    }

    @Test
    @DisplayName("paciente avalia consulta concluida; medico e autor vem da consulta")
    void reviewsCompletedAppointment() {
        Appointment appointment = existing(patient, AppointmentStatus.COMPLETED);

        reviewService.create(appointment.getId(), new CreateReviewRequest(5, "Otimo atendimento"));

        ArgumentCaptor<Review> saved = ArgumentCaptor.forClass(Review.class);
        verify(reviewRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getRating()).isEqualTo(5);
        assertThat(saved.getValue().getDoctor()).isSameAs(doctor);
        assertThat(saved.getValue().getAuthor()).isSameAs(patient);
    }

    @Test
    @DisplayName("nao avalia consulta que ainda nao aconteceu")
    void rejectsScheduledAppointment() {
        Appointment appointment = existing(patient, AppointmentStatus.SCHEDULED);

        assertThatThrownBy(() -> reviewService.create(appointment.getId(), new CreateReviewRequest(4, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("concluida");
        verify(reviewRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("nao avalia consulta de outro paciente")
    void rejectsOtherPatientsAppointment() {
        Appointment appointment = existing(TestData.user(patient.getRole(), "Carla Mendes"), AppointmentStatus.COMPLETED);

        assertThatThrownBy(() -> reviewService.create(appointment.getId(), new CreateReviewRequest(1, null)))
                .isInstanceOf(AccessDeniedException.class);
        verify(reviewRepository, never()).existsByAppointmentId(any());
    }

    @Test
    @DisplayName("nao avalia a mesma consulta duas vezes")
    void rejectsSecondReview() {
        Appointment appointment = existing(patient, AppointmentStatus.COMPLETED);
        when(reviewRepository.existsByAppointmentId(appointment.getId())).thenReturn(true);

        assertThatThrownBy(() -> reviewService.create(appointment.getId(), new CreateReviewRequest(3, null)))
                .isInstanceOf(ConflictException.class);
        verify(reviewRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("nota do medico tem media arredondada e notas sem voto aparecem com zero")
    void ratingFillsMissingStars() {
        when(reviewRepository.getStatsByDoctorId(doctor.getId())).thenReturn(new RatingStats(4.75, 4L));
        when(reviewRepository.getRatingDistribution(doctor.getId()))
                .thenReturn(List.of(new Object[] {5, 3L}, new Object[] {4, 1L}));

        DoctorRatingResponse rating = reviewService.getRating(doctor.getId());

        assertThat(rating.average()).isEqualTo(4.8);
        assertThat(rating.total()).isEqualTo(4L);
        assertThat(rating.distribution())
                .containsExactly(entry(1, 0L), entry(2, 0L), entry(3, 0L), entry(4, 1L), entry(5, 3L));
    }

    @Test
    @DisplayName("medico sem avaliacoes fica com media nula e total zero")
    void ratingWithoutReviews() {
        when(reviewRepository.getStatsByDoctorId(doctor.getId())).thenReturn(new RatingStats(null, 0L));
        when(reviewRepository.getRatingDistribution(doctor.getId())).thenReturn(List.of());

        DoctorRatingResponse rating = reviewService.getRating(doctor.getId());

        assertThat(rating.average()).isNull();
        assertThat(rating.total()).isZero();
        assertThat(rating.distribution().values()).containsOnly(0L);
    }

    private Appointment existing(User owner, AppointmentStatus status) {
        Appointment appointment = TestData.appointment(owner, doctor, specialty,
                Instant.now().minus(1, ChronoUnit.DAYS), status);
        when(appointmentRepository.findByIdWithDetails(appointment.getId())).thenReturn(Optional.of(appointment));
        return appointment;
    }
}
