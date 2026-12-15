package br.com.barberflow.notification;

/**
 * {@code PENDING} aguarda envio (ou nova tentativa); {@code PROCESSING} está
 * reservada por um processo; {@code SENT} foi aceita pelo servidor de e-mail; {@code FAILED}
 * esgotou as tentativas ou teve erro definitivo; {@code SKIPPED} deixou de valer
 * (agendamento cancelado, remarcado, sem e-mail, notificação desativada...).
 */
public enum OutboxStatus {
    PENDING, PROCESSING, SENT, FAILED, SKIPPED
}
