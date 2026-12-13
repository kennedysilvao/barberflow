package br.com.barberflow.notification;

/** Por que uma notificação deixou de ser enviada (gravado em {@code last_error}). */
public enum SkipReason {
    /** O agendamento foi remarcado ou mudou de status depois que a notificação foi criada. */
    STALE,
    /** O horário do agendamento já passou. */
    EXPIRED,
    /** A barbearia desativou este tipo de mensagem. */
    DISABLED,
    /** O cliente não autorizou (ou retirou a autorização de) mensagens pelo WhatsApp. */
    NO_CONSENT,
    /** O agendamento não existe mais. */
    NOT_FOUND,
    /** A barbearia está bloqueada pela plataforma. */
    ACCOUNT_BLOCKED,
    /** O plano da barbearia não inclui mensagens pelo WhatsApp. */
    PLAN_RESTRICTED
}
