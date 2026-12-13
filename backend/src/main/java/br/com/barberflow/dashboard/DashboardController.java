package br.com.barberflow.dashboard;

import br.com.barberflow.dashboard.DashboardReports.Csv;
import br.com.barberflow.dashboard.DashboardReports.ReportType;
import br.com.barberflow.dashboard.DashboardService.Dashboard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Indicadores e relatórios da barbearia. Datas no fuso da barbearia, {@code yyyy-MM-dd}, inclusivas.
 * Faturamento estimado só aparece para quem tem {@code REVENUE_VIEW}; para os demais vem {@code null}.
 */
@RestController
@RequestMapping("/api/dashboard")
@Tag(name = "Dashboard")
@PreAuthorize("hasAuthority('DASHBOARD_VIEW')")
public class DashboardController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final DashboardService service;
    private final DashboardReports reports;

    public DashboardController(DashboardService service, DashboardReports reports) {
        this.service = service;
        this.reports = reports;
    }

    @GetMapping
    @Operation(summary = "Indicadores do período e situação atual da agenda")
    public Dashboard get(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.dashboard(from, to);
    }

    @GetMapping("/report")
    @Operation(summary = "Relatório do período em CSV (agendamentos, barbeiros ou serviços)")
    public ResponseEntity<byte[]> report(
            @RequestParam ReportType type,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Csv csv = reports.export(type, from, to);
        return ResponseEntity.ok()
                .contentType(CSV)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(csv.filename()).build().toString())
                .body(csv.content().getBytes(StandardCharsets.UTF_8));
    }
}
