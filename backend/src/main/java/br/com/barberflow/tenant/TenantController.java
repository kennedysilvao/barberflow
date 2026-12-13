package br.com.barberflow.tenant;

import br.com.barberflow.media.MediaService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.validation.Normalize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/tenant")
@Tag(name = "Barbearia", description = "Dados da barbearia do usuário autenticado")
@PreAuthorize("hasAnyRole('OWNER', 'MANAGER', 'BARBER')")
public class TenantController {

    private final TenantService service;

    public TenantController(TenantService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Dados da barbearia atual")
    public TenantResponse get() {
        return TenantResponse.of(service.current());
    }

    @PutMapping
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    @Operation(summary = "Atualiza os dados cadastrais da barbearia atual")
    public TenantResponse update(@Valid @RequestBody UpdateTenantRequest req) {
        return TenantResponse.of(service.updateCurrent(req.toProfile()));
    }

    @PutMapping(path = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    @Operation(summary = "Envia o logo da barbearia (PNG ou JPEG, até 5 MB)")
    public TenantResponse uploadLogo(@RequestPart("file") MultipartFile file) {
        return TenantResponse.of(service.replaceLogo(file));
    }

    @DeleteMapping("/logo")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    @Operation(summary = "Remove o logo da barbearia")
    public TenantResponse removeLogo() {
        return TenantResponse.of(service.removeLogo());
    }

    @GetMapping("/settings")
    @Operation(summary = "Regras de agendamento, fuso horário e permissões configuráveis")
    public SettingsResponse settings() {
        return SettingsResponse.of(service.settings());
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    @Operation(summary = "Atualiza regras de agendamento, fuso horário e permissões do gerente")
    public SettingsResponse updateSettings(@Valid @RequestBody UpdateSettingsRequest req) {
        return SettingsResponse.of(service.updateSettings(req.toRules(), req.timezone()));
    }

    public record UpdateSettingsRequest(
            @NotNull Boolean autoConfirmAppointments,
            @NotNull @Min(value = 0, message = "Use de 0 a 10080 minutos.") @Max(value = 10080, message = "Use de 0 a 10080 minutos.") Integer minAdvanceMinutes,
            @NotNull @Min(value = 1, message = "Use de 1 a 365 dias.") @Max(value = 365, message = "Use de 1 a 365 dias.") Integer maxDaysAhead,
            @NotNull @Min(value = 0, message = "Use de 0 a 168 horas.") @Max(value = 168, message = "Use de 0 a 168 horas.") Integer cancellationMinHours,
            @NotNull Integer slotIntervalMinutes,
            @NotNull Boolean managerCanManageBarbers,
            @NotNull Boolean managerCanViewRevenue,
            @NotBlank(message = "Informe o fuso horário.") String timezone) {

        private static final List<Integer> SLOT_INTERVALS = List.of(5, 10, 15, 20, 30, 60);

        BookingRules toRules() {
            if (!SLOT_INTERVALS.contains(slotIntervalMinutes)) {
                throw ApiException.unprocessable("INVALID_SLOT_INTERVAL", "Intervalo entre horários inválido.");
            }
            return new BookingRules(autoConfirmAppointments, minAdvanceMinutes, maxDaysAhead, cancellationMinHours,
                    slotIntervalMinutes, managerCanManageBarbers, managerCanViewRevenue);
        }
    }

    public record SettingsResponse(boolean autoConfirmAppointments, int minAdvanceMinutes, int maxDaysAhead,
                                   int cancellationMinHours, int slotIntervalMinutes, boolean managerCanManageBarbers,
                                   boolean managerCanViewRevenue, String timezone, List<String> availableTimezones) {
        static SettingsResponse of(TenantService.SettingsView v) {
            TenantSettings s = v.settings();
            return new SettingsResponse(s.isAutoConfirmAppointments(), s.getMinAdvanceMinutes(), s.getMaxDaysAhead(),
                    s.getCancellationMinHours(), s.getSlotIntervalMinutes(), s.isManagerCanManageBarbers(),
                    s.isManagerCanViewRevenue(), v.timezone(), TimeZones.BRAZIL);
        }
    }

    public record UpdateTenantRequest(
            @NotBlank(message = "Informe o nome da barbearia.") @Size(max = 120) String tradeName,
            @Size(max = 160) String legalName,
            @Pattern(regexp = "^$|^[0-9./-]{14,18}$", message = "CNPJ inválido.") String cnpj,
            @Size(max = 20) String phone,
            @Size(max = 20) String whatsapp,
            @Email(message = "E-mail inválido.") @Size(max = 254) String email,
            @Size(max = 160) String addressStreet,
            @Size(max = 20) String addressNumber,
            @Size(max = 80) String addressComplement,
            @Size(max = 80) String addressDistrict,
            @Size(max = 80) String city,
            @Pattern(regexp = "^$|^[A-Za-z]{2}$", message = "UF inválida.") String state,
            @Pattern(regexp = "^$|^[0-9]{5}-?[0-9]{3}$", message = "CEP inválido.") String postalCode,
            @Size(max = 1000) String description) {

        public TenantProfile toProfile() {
            String cnpjDigits = Normalize.digits(cnpj);
            if (cnpjDigits != null && cnpjDigits.length() != 14) {
                throw ApiException.unprocessable("INVALID_CNPJ", "CNPJ inválido.");
            }
            return new TenantProfile(
                    Normalize.text(tradeName), Normalize.text(legalName), cnpjDigits,
                    Normalize.text(phone), Normalize.text(whatsapp), Normalize.email(email),
                    Normalize.text(addressStreet), Normalize.text(addressNumber),
                    Normalize.text(addressComplement), Normalize.text(addressDistrict),
                    Normalize.text(city), Normalize.upper(state), Normalize.digits(postalCode),
                    Normalize.text(description));
        }
    }

    public record TenantResponse(
            UUID id, String slug, String tradeName, String legalName, String cnpj, String phone,
            String whatsapp, String email, String addressStreet, String addressNumber,
            String addressComplement, String addressDistrict, String city, String state,
            String postalCode, String logoUrl, String description, String timezone,
            TenantStatus status, Instant createdAt) {

        public static TenantResponse of(Tenant t) {
            return new TenantResponse(t.getId(), t.getSlug(), t.getTradeName(), t.getLegalName(),
                    t.getCnpj(), t.getPhone(), t.getWhatsapp(), t.getEmail(), t.getAddressStreet(),
                    t.getAddressNumber(), t.getAddressComplement(), t.getAddressDistrict(), t.getCity(),
                    t.getState(), t.getPostalCode(), MediaService.url(t.getLogoMediaId()), t.getDescription(), t.getTimezone(),
                    t.getStatus(), t.getCreatedAt());
        }
    }
}
