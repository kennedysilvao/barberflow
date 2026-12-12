package br.com.barberflow.customer;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Clientes da barbearia atual. IDs de outra barbearia resultam em 404. */
@Service
public class CustomerService {

    private final CustomerRepository customers;
    private final AuditService audit;
    private final Clock clock;

    public CustomerService(CustomerRepository customers, AuditService audit, Clock clock) {
        this.customers = customers;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Busca por nome ou, se o termo tiver só dígitos (com ou sem máscara), por telefone.
     */
    @Transactional(readOnly = true)
    public Page<Customer> search(String query, Pageable pageable) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return customers.findAllByOrderByNameAsc(pageable);
        }
        String digits = q.replaceAll("\\D", "");
        if (!digits.isEmpty() && q.matches("[\\d\\s()+.-]+")) {
            return customers.findByPhoneContainingOrderByNameAsc(digits, pageable);
        }
        return customers.findByNameContainingIgnoreCaseOrderByNameAsc(q, pageable);
    }

    @Transactional(readOnly = true)
    public Customer require(UUID id) {
        return customers.findById(id).orElseThrow(() -> ApiException.notFound("Cliente"));
    }

    @Transactional(readOnly = true)
    public Map<UUID, Customer> byIds(Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : customers.findAllByIdIn(ids).stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity()));
    }

    @Transactional
    public Customer create(CustomerProfile profile, boolean whatsappOptIn) {
        customers.findByPhone(profile.phone()).ifPresent(existing -> {
            throw phoneTaken();
        });
        Customer customer = new Customer(profile);
        customer.setWhatsappConsent(whatsappOptIn, ConsentSource.STAFF, clock.instant());
        customers.save(customer);
        audit.record("CUSTOMER_CREATED", "customer", customer.getId(), null);
        return customer;
    }

    @Transactional
    public Customer update(UUID id, CustomerProfile profile, boolean whatsappOptIn) {
        Customer customer = require(id);
        if (customers.existsByPhoneAndIdNot(profile.phone(), id)) {
            throw phoneTaken();
        }
        boolean consentBefore = customer.isWhatsappOptIn();
        customer.update(profile);
        customer.setWhatsappConsent(whatsappOptIn, ConsentSource.STAFF, clock.instant());
        audit.record("CUSTOMER_UPDATED", "customer", id, consentBefore == whatsappOptIn ? null
                : Map.of("whatsappOptIn", whatsappOptIn));
        return customer;
    }

    /**
     * Cliente da página pública: localiza pelo telefone ou cadastra. Um cadastro
     * existente não tem o nome alterado (evita que terceiros renomeiem o cliente);
     * o consentimento só é acrescentado, nunca revogado por omissão.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Customer findOrCreateForOnlineBooking(String name, String phone, boolean whatsappOptIn) {
        Optional<Customer> existing = customers.findByPhone(phone);
        Customer customer = existing.orElseGet(() ->
                customers.saveAndFlush(new Customer(new CustomerProfile(name, phone, null, null, null))));
        if (whatsappOptIn) {
            customer.setWhatsappConsent(true, ConsentSource.ONLINE_BOOKING, clock.instant());
        }
        return customer;
    }

    private static ApiException phoneTaken() {
        return ApiException.conflict("CUSTOMER_PHONE_TAKEN", "Já existe um cliente com este telefone.");
    }
}
