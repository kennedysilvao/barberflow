package br.com.barberflow.notification;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Quais mensagens a barbearia envia e com quanta antecedência os lembretes saem. */
@Entity
@Table(name = "notification_preferences")
public class NotificationPreferences extends TenantScopedEntity {

    public static final int DEFAULT_FIRST_REMINDER_MINUTES = 24 * 60;
    public static final int DEFAULT_SECOND_REMINDER_MINUTES = 2 * 60;

    @Column(name = "confirmation_enabled", nullable = false)
    private boolean confirmationEnabled = true;

    @Column(name = "reschedule_enabled", nullable = false)
    private boolean rescheduleEnabled = true;

    @Column(name = "cancellation_enabled", nullable = false)
    private boolean cancellationEnabled = true;

    @Column(name = "first_reminder_enabled", nullable = false)
    private boolean firstReminderEnabled = true;

    @Column(name = "first_reminder_minutes", nullable = false)
    private int firstReminderMinutes = DEFAULT_FIRST_REMINDER_MINUTES;

    @Column(name = "second_reminder_enabled", nullable = false)
    private boolean secondReminderEnabled = true;

    @Column(name = "second_reminder_minutes", nullable = false)
    private int secondReminderMinutes = DEFAULT_SECOND_REMINDER_MINUTES;

    /** Padrão: tudo ativo, lembretes 24 h e 2 h antes. */
    public NotificationPreferences() {}

    void update(boolean confirmation, boolean reschedule, boolean cancellation, boolean firstReminder,
                int firstMinutes, boolean secondReminder, int secondMinutes) {
        this.confirmationEnabled = confirmation;
        this.rescheduleEnabled = reschedule;
        this.cancellationEnabled = cancellation;
        this.firstReminderEnabled = firstReminder;
        this.firstReminderMinutes = firstMinutes;
        this.secondReminderEnabled = secondReminder;
        this.secondReminderMinutes = secondMinutes;
    }

    /** Se o tipo de mensagem está ativo (lembrete: ao menos um dos dois). */
    boolean enabled(NotificationKind kind) {
        return switch (kind) {
            case CONFIRMATION -> confirmationEnabled;
            case RESCHEDULE -> rescheduleEnabled;
            case CANCELLATION -> cancellationEnabled;
            case REMINDER -> firstReminderEnabled || secondReminderEnabled;
        };
    }

    /** Antecedências (em minutos) dos lembretes ativos. */
    java.util.List<Integer> reminderOffsets() {
        java.util.List<Integer> offsets = new java.util.ArrayList<>();
        if (firstReminderEnabled) {
            offsets.add(firstReminderMinutes);
        }
        if (secondReminderEnabled && !(firstReminderEnabled && secondReminderMinutes == firstReminderMinutes)) {
            offsets.add(secondReminderMinutes);
        }
        return offsets;
    }

    public boolean isConfirmationEnabled() { return confirmationEnabled; }
    public boolean isRescheduleEnabled() { return rescheduleEnabled; }
    public boolean isCancellationEnabled() { return cancellationEnabled; }
    public boolean isFirstReminderEnabled() { return firstReminderEnabled; }
    public int getFirstReminderMinutes() { return firstReminderMinutes; }
    public boolean isSecondReminderEnabled() { return secondReminderEnabled; }
    public int getSecondReminderMinutes() { return secondReminderMinutes; }
}
