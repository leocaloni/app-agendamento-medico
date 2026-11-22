package com.pi.agendamento.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.pi.agendamento.config.CurrentUserProvider;
import com.pi.agendamento.dto.request.CreateExamRequest;
import com.pi.agendamento.dto.response.ExamFileResponse;
import com.pi.agendamento.dto.response.ExamResponse;
import com.pi.agendamento.entity.Appointment;
import com.pi.agendamento.entity.Doctor;
import com.pi.agendamento.entity.Exam;
import com.pi.agendamento.entity.Specialty;
import com.pi.agendamento.entity.User;
import com.pi.agendamento.enums.AppointmentStatus;
import com.pi.agendamento.exception.BusinessException;
import com.pi.agendamento.repository.AppointmentRepository;
import com.pi.agendamento.repository.ExamRepository;
import com.pi.agendamento.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ExamService - envio e compartilhamento de exames")
class ExamServiceTest {

    private static final int TEN_MB = 10 * 1024 * 1024;
    private static final byte[] PDF_HEADER = {0x25, 0x50, 0x44, 0x46};
    private static final byte[] PNG_HEADER = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    // inicio de um executavel do windows
    private static final byte[] EXE_HEADER = {0x4D, 0x5A, (byte) 0x90, 0x00};

    @Mock
    private ExamRepository examRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private FileStorageService fileStorageService;
    @Mock
    private CurrentUserProvider currentUserProvider;

    private ExamService examService;

    private User patient;
    private Doctor doctor;
    private Specialty specialty;
    private final CreateExamRequest metadata =
            new CreateExamRequest("Hemograma completo", LocalDate.now().minusDays(3), "Lab. Vida");

    @BeforeEach
    void setUp() {
        // o service registra acoes para depois do commit; fora do spring a sincronizacao precisa ser ligada a mao
        TransactionSynchronizationManager.initSynchronization();

        examService = new ExamService(examRepository, appointmentRepository, userRepository,
                fileStorageService, currentUserProvider);
        patient = TestData.patient();
        specialty = TestData.specialty();
        doctor = TestData.doctor(specialty, null);

        loggedInAs(patient);
        when(userRepository.findById(patient.getId())).thenReturn(Optional.of(patient));
        when(examRepository.saveAndFlush(any(Exam.class))).then(returnsFirstArg());
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Nested
    @DisplayName("ao enviar")
    class Upload {

        @Test
        @DisplayName("aceita PDF e guarda com nome gerado pelo sistema")
        void acceptsPdf() {
            ExamResponse response = examService.upload(metadata, file("hemograma.pdf", "application/pdf", PDF_HEADER, 100));

            assertThat(response.contentType()).isEqualTo("application/pdf");
            assertThat(response.fileName()).isEqualTo("hemograma.pdf");
            ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
            verify(fileStorageService).store(any(), key.capture());
            assertThat(key.getValue()).startsWith("exams/" + patient.getId() + "/").endsWith(".pdf");
        }

        @Test
        @DisplayName("aceita PNG enviado como application/octet-stream")
        void acceptsPngWithGenericContentType() {
            ExamResponse response = examService.upload(metadata,
                    file("raio-x.png", "application/octet-stream", PNG_HEADER, 100));

            assertThat(response.contentType()).isEqualTo("image/png");
        }

        @Test
        @DisplayName("recusa executavel renomeado para .pdf")
        void rejectsFakePdf() {
            assertRejected(file("exame.pdf", "application/pdf", EXE_HEADER, 100), "Tipo de arquivo nao aceito");
        }

        @Test
        @DisplayName("recusa quando o Content-Type nao bate com o conteudo")
        void rejectsMismatchedContentType() {
            assertRejected(file("imagem.pdf", "application/pdf", PNG_HEADER, 100), "nao corresponde");
        }

        @Test
        @DisplayName("recusa arquivo vazio")
        void rejectsEmptyFile() {
            assertRejected(new MockMultipartFile("file", "vazio.pdf", "application/pdf", new byte[0]), "obrigatorio");
        }

        @Test
        @DisplayName("aceita arquivo de exatamente 10MB (valor-limite)")
        void acceptsTenMegabytes() {
            examService.upload(metadata, file("grande.pdf", "application/pdf", PDF_HEADER, TEN_MB));

            verify(examRepository).saveAndFlush(any(Exam.class));
        }

        @Test
        @DisplayName("recusa arquivo de 10MB + 1 byte (valor-limite)")
        void rejectsTenMegabytesPlusOne() {
            assertRejected(file("grande.pdf", "application/pdf", PDF_HEADER, TEN_MB + 1), "10MB");
        }

        @Test
        @DisplayName("recusa o 51o exame do paciente")
        void rejectsAfterLimit() {
            when(examRepository.countByPatientId(patient.getId())).thenReturn(50L);

            assertRejected(file("exame.pdf", "application/pdf", PDF_HEADER, 100), "Limite");
        }

        @Test
        @DisplayName("nome com caminho nao escapa da pasta do paciente")
        void sanitizesPathInFileName() {
            ExamResponse response = examService.upload(metadata,
                    file("../../etc/passwd.pdf", "application/pdf", PDF_HEADER, 100));

            assertThat(response.fileName()).isEqualTo("passwd.pdf");
            ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
            verify(fileStorageService).store(any(), key.capture());
            assertThat(key.getValue()).doesNotContain("..").doesNotContain("passwd");
        }

        @Test
        @DisplayName("apaga o arquivo se a transacao for desfeita")
        void deletesFileOnRollback() {
            examService.upload(metadata, file("hemograma.pdf", "application/pdf", PDF_HEADER, 100));
            ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
            verify(fileStorageService).store(any(), key.capture());

            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

            verify(fileStorageService).delete(key.getValue());
        }

        private void assertRejected(MockMultipartFile file, String message) {
            assertThatThrownBy(() -> examService.upload(metadata, file))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining(message);
            verify(fileStorageService, never()).store(any(), anyString());
            verify(examRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("ao baixar e compartilhar")
    class Access {

        @Test
        @DisplayName("medico com o exame compartilhado consegue baixar")
        void sharedDoctorDownloads() {
            Exam exam = existingExam(patient);
            when(examRepository.isSharedWithDoctor(exam.getId(), doctor.getUser().getId())).thenReturn(true);
            Resource resource = mock(Resource.class);
            when(fileStorageService.load(exam.getStorageKey())).thenReturn(resource);
            loggedInAs(doctor.getUser());

            ExamFileResponse file = examService.download(exam.getId());

            assertThat(file.resource()).isSameAs(resource);
            assertThat(file.contentType()).isEqualTo("application/pdf");
        }

        @Test
        @DisplayName("medico sem compartilhamento nao baixa")
        void unsharedDoctorCannotDownload() {
            Exam exam = existingExam(patient);
            loggedInAs(doctor.getUser());

            assertThatThrownBy(() -> examService.download(exam.getId()))
                    .isInstanceOf(AccessDeniedException.class);
            verify(fileStorageService, never()).load(anyString());
        }

        @Test
        @DisplayName("paciente compartilha exame com a propria consulta agendada")
        void sharesWithOwnAppointment() {
            Exam exam = existingExam(patient);
            Appointment appointment = appointment(patient, AppointmentStatus.SCHEDULED);

            ExamResponse response = examService.share(exam.getId(), appointment.getId());

            assertThat(response.sharedAppointmentIds()).containsExactly(appointment.getId());
        }

        @Test
        @DisplayName("nao compartilha com consulta cancelada")
        void cannotShareWithCancelledAppointment() {
            Exam exam = existingExam(patient);
            Appointment appointment = appointment(patient, AppointmentStatus.CANCELLED);

            assertThatThrownBy(() -> examService.share(exam.getId(), appointment.getId()))
                    .isInstanceOf(BusinessException.class);
            assertThat(exam.getSharedWith()).isEmpty();
        }

        @Test
        @DisplayName("nao compartilha com consulta de outro paciente")
        void cannotShareWithOtherPatientsAppointment() {
            Exam exam = existingExam(patient);
            Appointment appointment = appointment(TestData.user(patient.getRole(), "Carla Mendes"),
                    AppointmentStatus.SCHEDULED);

            assertThatThrownBy(() -> examService.share(exam.getId(), appointment.getId()))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        @DisplayName("outro paciente nao apaga o exame")
        void otherPatientCannotDelete() {
            Exam exam = existingExam(patient);
            loggedInAs(TestData.user(patient.getRole(), "Carla Mendes"));

            assertThatThrownBy(() -> examService.delete(exam.getId()))
                    .isInstanceOf(AccessDeniedException.class);
            verify(examRepository, never()).delete(any());
        }

        @Test
        @DisplayName("ao apagar, o arquivo so sai do disco depois do commit")
        void deletesFileAfterCommit() {
            Exam exam = existingExam(patient);

            examService.delete(exam.getId());
            verify(fileStorageService, never()).delete(anyString());

            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
            verify(fileStorageService).delete(exam.getStorageKey());
        }

        private Exam existingExam(User owner) {
            Exam exam = new Exam();
            exam.setId(UUID.randomUUID());
            exam.setPatient(owner);
            exam.setTitle("Hemograma completo");
            exam.setExamDate(LocalDate.now().minusDays(3));
            exam.setFileName("hemograma.pdf");
            exam.setContentType("application/pdf");
            exam.setSizeBytes(100);
            exam.setStorageKey("exams/" + owner.getId() + "/arquivo.pdf");
            when(examRepository.findByIdWithDetails(exam.getId())).thenReturn(Optional.of(exam));
            return exam;
        }

        private Appointment appointment(User owner, AppointmentStatus status) {
            Appointment appointment = TestData.appointment(owner, doctor, specialty,
                    Instant.now().plus(2, ChronoUnit.DAYS), status);
            when(appointmentRepository.findById(appointment.getId())).thenReturn(Optional.of(appointment));
            return appointment;
        }
    }

    // arquivo com a assinatura no comeco e o resto preenchido ate o tamanho pedido
    private static MockMultipartFile file(String name, String contentType, byte[] header, int size) {
        byte[] content = Arrays.copyOf(header, size);
        return new MockMultipartFile("file", name, contentType, content);
    }

    private void loggedInAs(User user) {
        when(currentUserProvider.getId()).thenReturn(user.getId());
    }
}
