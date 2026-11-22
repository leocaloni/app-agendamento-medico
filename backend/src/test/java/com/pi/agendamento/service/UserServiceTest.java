package com.pi.agendamento.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.pi.agendamento.config.CurrentUserProvider;
import com.pi.agendamento.config.JwtService;
import com.pi.agendamento.dto.request.LoginRequest;
import com.pi.agendamento.dto.request.RegisterRequest;
import com.pi.agendamento.dto.request.UpdateHealthInfoRequest;
import com.pi.agendamento.dto.response.AuthResponse;
import com.pi.agendamento.dto.response.HealthInfoResponse;
import com.pi.agendamento.entity.User;
import com.pi.agendamento.enums.BloodType;
import com.pi.agendamento.enums.Role;
import com.pi.agendamento.exception.BusinessException;
import com.pi.agendamento.exception.ConflictException;
import com.pi.agendamento.repository.DoctorRepository;
import com.pi.agendamento.repository.HealthPlanRepository;
import com.pi.agendamento.repository.SpecialtyRepository;
import com.pi.agendamento.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("UserService - cadastro, login e dados de saude")
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private DoctorRepository doctorRepository;
    @Mock
    private SpecialtyRepository specialtyRepository;
    @Mock
    private HealthPlanRepository healthPlanRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private CurrentUserProvider currentUserProvider;

    private UserService userService;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(any())).thenReturn("hash-bcrypt");
        when(jwtService.generateToken(any(), any())).thenReturn("token-jwt");
        userService = new UserService(userRepository, doctorRepository, specialtyRepository,
                healthPlanRepository, passwordEncoder, jwtService, currentUserProvider);
    }

    @Nested
    @DisplayName("ao cadastrar")
    class Register {

        @Test
        @DisplayName("cria paciente com e-mail normalizado e senha criptografada")
        void registersPatient() {
            AuthResponse response = userService.register(request("  Bruno@Teste.COM "));

            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(userRepository).save(saved.capture());
            assertThat(saved.getValue().getEmail()).isEqualTo("bruno@teste.com");
            assertThat(saved.getValue().getPasswordHash()).isEqualTo("hash-bcrypt").isNotEqualTo("senha12345");
            assertThat(saved.getValue().getRole()).isEqualTo(Role.PATIENT);
            assertThat(response.token()).isEqualTo("token-jwt");
        }

        @Test
        @DisplayName("recusa e-mail ja cadastrado")
        void rejectsDuplicateEmail() {
            when(userRepository.existsByEmail("bruno@teste.com")).thenReturn(true);

            assertThatThrownBy(() -> userService.register(request("bruno@teste.com")))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Email");
            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("recusa CPF ja cadastrado")
        void rejectsDuplicateCpf() {
            when(userRepository.existsByCpf("12345678901")).thenReturn(true);

            assertThatThrownBy(() -> userService.register(request("bruno@teste.com")))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("CPF");
            verify(userRepository, never()).save(any());
        }

        private RegisterRequest request(String email) {
            return new RegisterRequest("Bruno Cardoso", email, "senha12345", "12345678901",
                    "11922222222", LocalDate.of(1988, 1, 23), null);
        }
    }

    @Nested
    @DisplayName("ao fazer login")
    class Login {

        private User user;

        @BeforeEach
        void setUp() {
            user = TestData.patient();
            when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("senha12345", user.getPasswordHash())).thenReturn(true);
        }

        @Test
        @DisplayName("entra com e-mail e senha corretos")
        void logsIn() {
            AuthResponse response = userService.authenticate(new LoginRequest(user.getEmail(), "senha12345"));

            assertThat(response.token()).isEqualTo("token-jwt");
            assertThat(response.user().id()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("recusa senha errada")
        void rejectsWrongPassword() {
            assertThatThrownBy(() -> userService.authenticate(new LoginRequest(user.getEmail(), "errada123")))
                    .isInstanceOf(BadCredentialsException.class);
        }

        @Test
        @DisplayName("recusa usuario desativado mesmo com a senha certa")
        void rejectsInactiveUser() {
            user.setActive(false);

            assertThatThrownBy(() -> userService.authenticate(new LoginRequest(user.getEmail(), "senha12345")))
                    .isInstanceOf(BadCredentialsException.class);
        }

        @Test
        @DisplayName("e-mail inexistente da o mesmo erro e ainda compara a senha (nao revela quem tem conta)")
        void unknownEmailLooksLikeWrongPassword() {
            assertThatThrownBy(() -> userService.authenticate(new LoginRequest("ninguem@teste.com", "senha12345")))
                    .isInstanceOf(BadCredentialsException.class)
                    .hasMessage("Email ou senha invalidos");
            verify(passwordEncoder).matches(eq("senha12345"), any());
        }
    }

    @Nested
    @DisplayName("dados de saude")
    class Health {

        @Test
        @DisplayName("paciente salva os dados e texto em branco vira vazio")
        void patientUpdatesHealthInfo() {
            User patient = loggedIn(Role.PATIENT);

            HealthInfoResponse response = userService.updateHealthInfo(new UpdateHealthInfoRequest(
                    BloodType.O_POSITIVE, 178, new BigDecimal("82.5"), "  Dipirona  ", "   ", null,
                    "Paula Cardoso", "11977777777"));

            assertThat(response.bloodType()).isEqualTo(BloodType.O_POSITIVE);
            assertThat(response.allergies()).isEqualTo("Dipirona");
            assertThat(response.chronicConditions()).isNull();
            assertThat(patient.getHealthInfo().getHeightCm()).isEqualTo(178);
        }

        @Test
        @DisplayName("paciente sem dados recebe tudo vazio em vez de erro")
        void emptyHealthInfo() {
            loggedIn(Role.PATIENT);

            HealthInfoResponse response = userService.getHealthInfo();

            assertThat(response.bloodType()).isNull();
            assertThat(response.allergies()).isNull();
        }

        @Test
        @DisplayName("medico nao pode preencher dados de saude")
        void doctorCannotUpdateHealthInfo() {
            User doctor = loggedIn(Role.DOCTOR);

            assertThatThrownBy(() -> userService.updateHealthInfo(new UpdateHealthInfoRequest(
                    BloodType.A_NEGATIVE, null, null, null, null, null, null, null)))
                    .isInstanceOf(BusinessException.class);
            assertThat(doctor.getHealthInfo()).isNull();
        }

        private User loggedIn(Role role) {
            User user = TestData.user(role, "Bruno Cardoso");
            when(currentUserProvider.getId()).thenReturn(user.getId());
            when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
            return user;
        }
    }
}
