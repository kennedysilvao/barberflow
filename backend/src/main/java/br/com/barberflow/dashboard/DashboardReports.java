package br.com.barberflow.dashboard;

import br.com.barberflow.appointment.Actor;
import br.com.barberflow.appointment.AppointmentFact;
import br.com.barberflow.appointment.AppointmentSource;
import br.com.barberflow.appointment.AppointmentStatus;
import br.com.barberflow.audit.AuditService;
import br.com.barberflow.barber.Barber;
import br.com.barberflow.customer.Customer;
import br.com.barberflow.customer.CustomerService;
import br.com.barberflow.dashboard.DashboardService.BarberRow;
import br.com.barberflow.dashboard.DashboardService.Dashboard;
import br.com.barberflow.dashboard.DashboardService.PeriodData;
import br.com.barberflow.dashboard.DashboardService.ServiceRow;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relatórios básicos em CSV, no formato do Excel em português: separador {@code ;}, vírgula
 * decimal e BOM UTF-8. Células que começam com {@code = + - @} ganham um apóstrofo para não
 * virar fórmula ao abrir a planilha (CSV injection). O valor só sai para quem vê o faturamento.
 */
@Service
public class DashboardReports {

    /** Tipos de relatório disponíveis. */
    public enum ReportType { APPOINTMENTS, BARBERS, SERVICES }

    public record Csv(String filename, String content) {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private static final Map<AppointmentStatus, String> STATUS = Map.of(
            AppointmentStatus.PENDING, "Pendente",
            AppointmentStatus.CONFIRMED, "Confirmado",
            AppointmentStatus.COMPLETED, "Concluído",
            AppointmentStatus.CANCELLED, "Cancelado",
            AppointmentStatus.NO_SHOW, "Não compareceu");

    private final DashboardService dashboard;
    private final CustomerService customers;
    private final AuditService audit;

    public DashboardReports(DashboardService dashboard, CustomerService customers, AuditService audit) {
        this.dashboard = dashboard;
        this.customers = customers;
        this.audit = audit;
    }

    @Transactional
    public Csv export(ReportType type, LocalDate from, LocalDate to) {
        List<List<String>> rows = switch (type) {
            case APPOINTMENTS -> appointments(dashboard.period(from, to));
            case BARBERS -> barbers(dashboard.dashboard(from, to));
            case SERVICES -> services(dashboard.dashboard(from, to));
        };
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("type", type.name());
        details.put("from", from.toString());
        details.put("to", to.toString());
        details.put("rows", rows.size() - 1);
        audit.record("REPORT_EXPORTED", "report", null, details);
        String name = "barberflow-" + type.name().toLowerCase() + "-" + FILE_DATE.format(from) + "-a-"
                + FILE_DATE.format(to) + ".csv";
        return new Csv(name, toCsv(rows));
    }

    private List<List<String>> appointments(PeriodData data) {
        boolean money = data.revenueVisible();
        Map<UUID, Customer> people = customers.byIds(
                data.facts().stream().map(AppointmentFact::customerId).distinct().toList());
        List<List<String>> rows = new ArrayList<>();
        List<String> header = new ArrayList<>(List.of("Data", "Hora", "Cliente", "Barbeiro", "Serviço", "Status",
                "Cancelado por", "Origem"));
        if (money) {
            header.add("Valor (R$)");
        }
        rows.add(header);
        for (AppointmentFact f : data.facts()) {
            ZonedDateTime at = f.startsAt().atZone(data.zone());
            Customer customer = people.get(f.customerId());
            Barber barber = data.barbers().get(f.barberId());
            List<String> row = new ArrayList<>(List.of(
                    DATE.format(at), TIME.format(at),
                    customer == null ? "" : customer.getName(),
                    barber == null ? "" : barber.getName(),
                    f.serviceName(),
                    STATUS.get(f.status()),
                    f.cancelledBy() == null ? "" : (f.cancelledBy() == Actor.CUSTOMER ? "Cliente" : "Barbearia"),
                    f.source() == AppointmentSource.ONLINE ? "Online" : "Painel"));
            if (money) {
                row.add(money(f.priceCents()));
            }
            rows.add(row);
        }
        return rows;
    }

    private List<List<String>> barbers(Dashboard d) {
        List<List<String>> rows = new ArrayList<>();
        List<String> header = new ArrayList<>(List.of("Barbeiro", "Agendamentos", "Concluídos", "Cancelados",
                "Não compareceu"));
        if (d.revenueVisible()) {
            header.add("Faturamento estimado (R$)");
        }
        rows.add(header);
        for (BarberRow b : d.barbers()) {
            List<String> row = new ArrayList<>(List.of(b.name(), String.valueOf(b.booked()),
                    String.valueOf(b.completed()), String.valueOf(b.cancelled()), String.valueOf(b.noShow())));
            if (d.revenueVisible()) {
                row.add(money(b.revenueCents()));
            }
            rows.add(row);
        }
        return rows;
    }

    private List<List<String>> services(Dashboard d) {
        List<List<String>> rows = new ArrayList<>();
        List<String> header = new ArrayList<>(List.of("Serviço", "Agendamentos", "Concluídos"));
        if (d.revenueVisible()) {
            header.add("Faturamento estimado (R$)");
        }
        rows.add(header);
        for (ServiceRow s : d.services()) {
            List<String> row = new ArrayList<>(List.of(s.name(), String.valueOf(s.booked()),
                    String.valueOf(s.completed())));
            if (d.revenueVisible()) {
                row.add(money(s.revenueCents()));
            }
            rows.add(row);
        }
        return rows;
    }

    static String money(long cents) {
        String sign = cents < 0 ? "-" : "";
        long abs = Math.abs(cents);
        return sign + (abs / 100) + "," + String.format("%02d", abs % 100);
    }

    static String toCsv(List<List<String>> rows) {
        StringBuilder out = new StringBuilder("﻿");
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    out.append(';');
                }
                out.append(cell(row.get(i)));
            }
            out.append("\r\n");
        }
        return out.toString();
    }

    static String cell(String raw) {
        String value = raw == null ? "" : raw;
        if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) {
            value = "'" + value;
        }
        if (value.contains(";") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            value = "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
