package br.com.barberflow.barber;

import java.util.UUID;

/**
 * Publicado na transação de cadastro de um barbeiro. Outros módulos reagem sem
 * criar dependência do módulo de barbeiros para eles (ex.: a agenda copia o
 * horário de funcionamento como jornada inicial).
 */
public record BarberCreatedEvent(UUID barberId) {}
