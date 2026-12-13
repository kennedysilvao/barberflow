package br.com.barberflow.notification;

/**
 * {@code PENDING} aguarda envio (ou nova tentativa); {@code PROCESSING} está
 * reservada por um processo; {@code SENT} foi aceita pela Meta; {@code FAILED}
 * esgotou as tentativas ou teve erro definitivo; {@code SKIPPED} deixou de valer
 * (agendamento cancelado, remarcado, sem consentimento, notificação desativada...).
 */
public enum OutboxStatus {
    PENDING, PROCESSING, SENT, FAILED, SKIPPED
}
