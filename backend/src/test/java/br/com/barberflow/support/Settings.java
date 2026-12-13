package br.com.barberflow.support;

import java.util.HashMap;
import java.util.Map;

/** Corpo válido para PUT /api/tenant/settings. */
public final class Settings {

    private Settings() {}

    public static Map<String, Object> body(boolean managerCanManageBarbers) {
        return body(managerCanManageBarbers, false);
    }

    public static Map<String, Object> body(boolean managerCanManageBarbers, boolean managerCanViewRevenue) {
        Map<String, Object> body = new HashMap<>();
        body.put("autoConfirmAppointments", true);
        body.put("minAdvanceMinutes", 60);
        body.put("maxDaysAhead", 30);
        body.put("cancellationMinHours", 2);
        body.put("slotIntervalMinutes", 15);
        body.put("managerCanManageBarbers", managerCanManageBarbers);
        body.put("managerCanViewRevenue", managerCanViewRevenue);
        body.put("timezone", "America/Sao_Paulo");
        return body;
    }
}
