package br.com.barberflow.tenant;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.media.MediaFile;
import br.com.barberflow.media.MediaService;
import br.com.barberflow.media.MediaService.ImageUse;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.TenantContext;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Operações sobre a barbearia do usuário autenticado (sempre o tenant do contexto). */
@Service
public class TenantService {

    public record SettingsView(TenantSettings settings, String timezone) {}

    private final TenantRepository tenants;
    private final TenantSettingsRepository settings;
    private final MediaService media;
    private final AuditService audit;

    public TenantService(TenantRepository tenants, TenantSettingsRepository settings, MediaService media,
                         AuditService audit) {
        this.tenants = tenants;
        this.settings = settings;
        this.media = media;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Tenant current() {
        return load();
    }

    /** Fuso horário da barbearia atual (para converter horários locais). */
    @Transactional(readOnly = true)
    public ZoneId zone() {
        return ZoneId.of(load().getTimezone());
    }

    @Transactional
    public Tenant updateCurrent(TenantProfile profile) {
        Tenant tenant = load();
        tenant.updateProfile(profile);
        audit.record("TENANT_PROFILE_UPDATED", "tenant", tenant.getId(), null);
        return tenant;
    }

    @Transactional(readOnly = true)
    public SettingsView settings() {
        return new SettingsView(loadSettings(), load().getTimezone());
    }

    @Transactional
    public SettingsView updateSettings(BookingRules rules, String timezone) {
        if (!TimeZones.isSupported(timezone)) {
            throw ApiException.unprocessable("INVALID_TIMEZONE", "Fuso horário não suportado.");
        }
        Tenant tenant = load();
        TenantSettings current = loadSettings();
        current.update(rules);
        tenant.changeTimezone(timezone);
        audit.record("TENANT_SETTINGS_UPDATED", "tenant", tenant.getId(),
                Map.of("timezone", timezone, "managerCanManageBarbers", rules.managerCanManageBarbers(),
                        "managerCanViewRevenue", rules.managerCanViewRevenue()));
        return new SettingsView(current, timezone);
    }

    @Transactional
    public Tenant replaceLogo(MultipartFile upload) {
        Tenant tenant = load();
        MediaFile stored = media.store(upload, ImageUse.LOGO);
        media.delete(tenant.replaceLogo(stored.getId()));
        audit.record("TENANT_LOGO_UPDATED", "tenant", tenant.getId(), null);
        return tenant;
    }

    @Transactional
    public Tenant removeLogo() {
        Tenant tenant = load();
        media.delete(tenant.replaceLogo(null));
        audit.record("TENANT_LOGO_REMOVED", "tenant", tenant.getId(), null);
        return tenant;
    }

    private Tenant load() {
        return tenants.findById(TenantContext.requireTenantId())
                .orElseThrow(() -> ApiException.notFound("Barbearia"));
    }

    private TenantSettings loadSettings() {
        return settings.findById(TenantContext.requireTenantId())
                .orElseThrow(() -> ApiException.notFound("Configurações"));
    }
}
