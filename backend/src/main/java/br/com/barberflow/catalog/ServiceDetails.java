package br.com.barberflow.catalog;

/** Dados de um serviço, já normalizados. Preço em centavos. */
public record ServiceDetails(String name, String description, int priceCents, int durationMinutes) {}
