package br.com.barberflow.tenant;

/** Regras de agendamento e de acesso configuráveis pela barbearia (já validadas). */
public record BookingRules(
        boolean autoConfirmAppointments,
        int minAdvanceMinutes,
        int maxDaysAhead,
        int cancellationMinHours,
        int slotIntervalMinutes,
        boolean managerCanManageBarbers,
        boolean managerCanViewRevenue) {}
