package br.com.barberflow.customer;

import java.time.LocalDate;

/** Dados cadastrais do cliente, já validados e normalizados. */
public record CustomerProfile(String name, String phone, String email, LocalDate birthDate, String notes) {}
