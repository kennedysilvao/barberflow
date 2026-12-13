package br.com.barberflow.notification;

import br.com.barberflow.whatsapp.TemplatePurpose;

public enum NotificationKind {
    CONFIRMATION(TemplatePurpose.CONFIRMATION),
    REMINDER(TemplatePurpose.REMINDER),
    CANCELLATION(TemplatePurpose.CANCELLATION),
    RESCHEDULE(TemplatePurpose.RESCHEDULE);

    private final TemplatePurpose purpose;

    NotificationKind(TemplatePurpose purpose) {
        this.purpose = purpose;
    }

    public TemplatePurpose purpose() {
        return purpose;
    }
}
