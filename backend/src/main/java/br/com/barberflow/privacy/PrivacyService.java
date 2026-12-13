package br.com.barberflow.privacy;

import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.appointment.ManageTokenDirectory;
import br.com.barberflow.audit.AuditService;
import br.com.barberflow.customer.Customer;
import br.com.barberflow.customer.CustomerService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.PublicTenantDirectory;
import br.com.barberflow.whatsapp.WhatsAppService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Direitos do titular (LGPD) sobre os dados de clientes da barbearia: pedido de
 * exclusão pelo link do agendamento, atendimento (anonimização) ou recusa
 * fundamentada pela barbearia.
 *
 * <p>Anonimizar em vez de apagar a linha: os agendamentos (agenda, indicadores,
 * faturamento estimado) continuam válidos, mas nada neles identifica a pessoa.
 */
@Service
public class PrivacyService {

    public record RequestView(DataDeletionRequest request, Customer customer) {}

    private final DataDeletionRequestRepository requests;
    private final CustomerService customers;
    private final AppointmentService appointments;
    private final WhatsAppService whatsApp;
    private final ManageTokenDirectory manageTokens;
    private final PublicTenantDirectory tenants;
    private final AttemptLimiter limiter;
    private final PrivacyProperties properties;
    private final TenantTransactions tx;
    private final AuditService audit;
    private final Clock clock;

    public PrivacyService(DataDeletionRequestRepository requests, CustomerService customers,
                          AppointmentService appointments, WhatsAppService whatsApp,
                          ManageTokenDirectory manageTokens, PublicTenantDirectory tenants, AttemptLimiter limiter,
                          PrivacyProperties properties, TenantTransactions tx, AuditService audit, Clock clock) {
        this.requests = requests;
        this.customers = customers;
        this.appointments = appointments;
        this.whatsApp = whatsApp;
        this.manageTokens = manageTokens;
        this.tenants = tenants;
        this.limiter = limiter;
        this.properties = properties;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- cliente (sem login)

    /**
     * Pedido feito pelo cliente no link de gestão do agendamento. Repetir o pedido
     * não cria outro. Não revela nada além de "recebido".
     */
    public void requestFromManageLink(String token, String clientIp) {
        if (!limiter.tryConsume("privacy:ip:" + clientIp, properties.requestsPerIp(), properties.requestWindow())) {
            throw ApiException.tooManyRequests("Muitas tentativas. Aguarde alguns minutos e tente novamente.");
        }
        ManageTokenDirectory.Located located = manageTokens.find(token)
                .filter(l -> tenants.isActive(l.tenantId()))
                .orElseThrow(() -> ApiException.notFound("Agendamento"));
        try {
            tx.inTenant(located.tenantId(), () -> {
                UUID customerId = appointments.findInternal(located.appointmentId())
                        .map(v -> v.customer().getId())
                        .orElseThrow(() -> ApiException.notFound("Agendamento"));
                if (requests.findByCustomerIdAndStatus(customerId, DeletionRequestStatus.PENDING).isEmpty()) {
                    DataDeletionRequest request = requests.save(
                            new DataDeletionRequest(customerId, DeletionRequestSource.CUSTOMER_LINK, clock.instant()));
                    audit.recordFor(located.tenantId(), null, "DATA_DELETION_REQUESTED", "data_deletion_request",
                            request.getId(), Map.of("source", DeletionRequestSource.CUSTOMER_LINK.name()));
                }
                return null;
            });
        } catch (DataIntegrityViolationException e) {
            // Dois pedidos simultâneos: o índice único manteve um só, que é o resultado esperado.
        }
    }

    // ---------------------------------------------------------------- barbearia

    @Transactional(readOnly = true)
    public List<RequestView> list(DeletionRequestStatus status) {
        List<DataDeletionRequest> found = status == null
                ? requests.findTop200ByOrderByRequestedAtDesc()
                : requests.findTop200ByStatusOrderByRequestedAtAsc(status);
        var byId = customers.byIds(found.stream().map(DataDeletionRequest::getCustomerId).toList());
        return found.stream().map(r -> new RequestView(r, byId.get(r.getCustomerId()))).toList();
    }

    @Transactional(readOnly = true)
    public long pendingCount() {
        return requests.countByStatus(DeletionRequestStatus.PENDING);
    }

    /**
     * Exclui os dados pessoais do cliente. Atende a solicitação em aberto, se houver;
     * sem solicitação, registra uma da própria barbearia (pedido feito por outro canal).
     */
    @Transactional
    public RequestView anonymize(UUID customerId) {
        Customer customer = customers.require(customerId);
        if (customer.isAnonymized()) {
            throw ApiException.conflict("CUSTOMER_ANONYMIZED", "Os dados deste cliente já foram excluídos.");
        }
        if (appointments.hasOpenAppointments(customerId)) {
            throw ApiException.unprocessable("CUSTOMER_HAS_OPEN_APPOINTMENTS",
                    "O cliente tem agendamentos em aberto. Conclua ou cancele-os antes de excluir os dados.");
        }
        UUID userId = CurrentUser.require().userId();
        DataDeletionRequest request = requests.findByCustomerIdAndStatus(customerId, DeletionRequestStatus.PENDING)
                .orElseGet(() -> requests.save(
                        new DataDeletionRequest(customerId, DeletionRequestSource.STAFF, clock.instant())));

        customers.anonymize(customer).ifPresent(phone -> whatsApp.forgetContact(whatsAppForms(phone)));
        appointments.eraseCustomerData(customerId);
        request.complete(userId, clock.instant());
        // Sem nome nem telefone: a auditoria guarda só os identificadores.
        audit.record("CUSTOMER_ANONYMIZED", "customer", customerId, Map.of("requestId", request.getId().toString()));
        return new RequestView(request, customer);
    }

    @Transactional
    public RequestView reject(UUID requestId, String reason) {
        DataDeletionRequest request = requests.findById(requestId)
                .orElseThrow(() -> ApiException.notFound("Solicitação"));
        if (request.getStatus() != DeletionRequestStatus.PENDING) {
            throw ApiException.conflict("REQUEST_ALREADY_RESOLVED", "Esta solicitação já foi respondida.");
        }
        if (reason == null || reason.isBlank()) {
            throw ApiException.unprocessable("REASON_REQUIRED", "Informe o motivo legal para manter os dados.");
        }
        request.reject(CurrentUser.require().userId(), reason, clock.instant());
        audit.record("DATA_DELETION_REJECTED", "data_deletion_request", requestId, null);
        return new RequestView(request, customers.require(request.getCustomerId()));
    }

    /** Formas em que o número pode ter chegado pelo WhatsApp (com e sem o nono dígito). */
    static List<String> whatsAppForms(String phone) {
        List<String> forms = new ArrayList<>(List.of(phone));
        if (phone.length() == 13 && phone.charAt(4) == '9') {
            forms.add(phone.substring(0, 4) + phone.substring(5));
        }
        return forms;
    }
}
