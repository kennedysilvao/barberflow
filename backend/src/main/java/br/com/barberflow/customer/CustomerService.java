package br.com.barberflow.customer;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import java.time.Clock;
import java.util.Collection;
import java.util.Map;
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
    public Customer create(CustomerProfile profile) {
        if (profile.email() != null && customers.findByEmail(profile.email()).isPresent()) {
            throw emailTaken();
        }
        Customer customer = new Customer(profile);
        customers.save(customer);
        audit.record("CUSTOMER_CREATED", "customer", customer.getId(), null);
        return customer;
    }

    @Transactional
    public Customer update(UUID id, CustomerProfile profile) {
        Customer customer = require(id);
        if (customer.isAnonymized()) {
            throw ApiException.unprocessable("CUSTOMER_ANONYMIZED",
                    "Os dados deste cliente foram excluídos e não podem ser editados.");
        }
        if (profile.email() != null && customers.existsByEmailAndIdNot(profile.email(), id)) {
            throw emailTaken();
        }
        customer.update(profile);
        audit.record("CUSTOMER_UPDATED", "customer", id, null);
        return customer;
    }

    /**
     * Cliente da página pública: localiza pelo e-mail ou cadastra. Um cadastro
     * existente não tem nome nem telefone alterados (evita que terceiros, só com o
     * e-mail, mudem os dados do cliente).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Customer findOrCreateForOnlineBooking(String name, String phone, String email) {
        return customers.findByEmail(email).orElseGet(() ->
                customers.saveAndFlush(new Customer(new CustomerProfile(name, phone, email, null, null))));
    }

    /**
     * Exclui os dados pessoais do cliente (LGPD). Não audita: quem orquestra a
     * exclusão registra o evento.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void anonymize(Customer customer) {
        customer.anonymize(clock.instant());
    }

    private static ApiException emailTaken() {
        return ApiException.conflict("CUSTOMER_EMAIL_TAKEN", "Já existe um cliente com este e-mail.");
    }
}
