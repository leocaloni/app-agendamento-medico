package com.pi.agendamento.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.UUID;

import com.pi.agendamento.entity.Appointment;
import com.pi.agendamento.entity.Doctor;
import com.pi.agendamento.entity.HealthPlan;
import com.pi.agendamento.entity.Specialty;
import com.pi.agendamento.entity.User;
import com.pi.agendamento.enums.AppointmentStatus;
import com.pi.agendamento.enums.AppointmentType;
import com.pi.agendamento.enums.PaymentType;
import com.pi.agendamento.enums.Role;

// entidades prontas para os testes unitarios, sem banco
final class TestData {

    private TestData() {
    }

    static User user(Role role, String fullName) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(fullName);
        user.setEmail(fullName.toLowerCase().replace(' ', '.') + "@teste.com");
        user.setPasswordHash("hash");
        user.setCpf("12345678901");
        user.setRole(role);
        user.setActive(true);
        return user;
    }

    static User patient() {
        return user(Role.PATIENT, "Bruno Cardoso");
    }

    static Specialty specialty() {
        Specialty specialty = new Specialty();
        specialty.setId(UUID.randomUUID());
        specialty.setName("Cardiologia");
        specialty.setActive(true);
        return specialty;
    }

    static HealthPlan healthPlan(String name) {
        HealthPlan healthPlan = new HealthPlan();
        healthPlan.setId(UUID.randomUUID());
        healthPlan.setName(name);
        healthPlan.setActive(true);
        return healthPlan;
    }

    // atende todos os dias das 08:00 as 12:00; primeira consulta 60 min, retorno 30 min
    static Doctor doctor(Specialty specialty, HealthPlan acceptedPlan) {
        Doctor doctor = new Doctor();
        doctor.setId(UUID.randomUUID());
        doctor.setUser(user(Role.DOCTOR, "Ana Ribeiro"));
        doctor.setWorkStartTime(LocalTime.of(8, 0));
        doctor.setWorkEndTime(LocalTime.of(12, 0));
        doctor.setWorkDays(EnumSet.allOf(DayOfWeek.class));
        doctor.setFirstVisitDurationMin(60);
        doctor.setReturnDurationMin(30);
        doctor.setConsultationPrice(new BigDecimal("350.00"));
        doctor.getSpecialties().add(specialty);
        if (acceptedPlan != null) {
            doctor.getAcceptedPlans().add(acceptedPlan);
        }
        return doctor;
    }

    static Appointment appointment(User patient, Doctor doctor, Specialty specialty,
                                   Instant startAt, AppointmentStatus status) {
        Appointment appointment = new Appointment();
        appointment.setId(UUID.randomUUID());
        appointment.setPatient(patient);
        appointment.setDoctor(doctor);
        appointment.setSpecialty(specialty);
        appointment.setStartAt(startAt);
        appointment.setEndAt(startAt.plus(Duration.ofMinutes(60)));
        appointment.setType(AppointmentType.PRIMEIRA_CONSULTA);
        appointment.setStatus(status);
        appointment.setPaymentType(PaymentType.PARTICULAR);
        return appointment;
    }
}
