package br.com.barberflow.barber;

/**
 * Dados cadastrais do barbeiro, já normalizados.
 *
 * @param phone E.164 sem "+" (ex.: 5511999990000)
 */
public record BarberProfile(String name, String phone, String email, String bio) {}
