package br.com.barberflow.whatsapp;

/** Finalidade de um modelo de mensagem, com o nome sugerido na Meta. */
public enum TemplatePurpose {
    CONFIRMATION("appointment_confirmation"),
    REMINDER("appointment_reminder"),
    CANCELLATION("appointment_cancelled"),
    RESCHEDULE("appointment_rescheduled");

    public static final String DEFAULT_LANGUAGE = "pt_BR";

    private final String defaultName;

    TemplatePurpose(String defaultName) {
        this.defaultName = defaultName;
    }

    public String defaultName() {
        return defaultName;
    }
}
