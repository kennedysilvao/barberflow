package br.com.barberflow.notification;

/** Por que uma notificação deixou de ser enviada (gravado em {@code last_error}). */
public enum SkipReason {
    /** O agendamento foi remarcado ou mudou de status depois que a notificação foi criada. */
    STALE,
    /** O horário do agendamento já passou. */
    EXPIRED,
    /** A barbearia desativou este tipo de mensagem. */
    DISABLED,
    /** O cliente não tem e-mail (ou teve os dados excluídos). */
    NO_EMAIL,
    /** O agendamento não existe mais. */
    NOT_FOUND,
    /** A barbearia está bloqueada pela plataforma. */
    ACCOUNT_BLOCKED,
    /** Histórico do envio pelo WhatsApp: o cliente não autorizou mensagens. Não é mais gerado. */
    NO_CONSENT,
    /** Histórico do envio pelo WhatsApp: o plano não incluía mensagens. Não é mais gerado. */
    PLAN_RESTRICTED
}
