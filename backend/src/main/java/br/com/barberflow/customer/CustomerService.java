package br.com.barberflow.customer;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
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
        if (customer.isAnonymized()) {
            throw ApiException.unprocessable("CUSTOMER_ANONYMIZED",
                    "Os dados deste cliente foram excluídos e não podem ser editados.");
        }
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
     * existente não tem nome nem e-mail alterados (evita que terceiros, só com o
     * telefone, renomeiem o cliente ou desviem os avisos dele); o e-mail só é
     * preenchido se o cadastro ainda não tinha. O e-mail informado fica no próprio
     * agendamento, para onde vão as notificações dele.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Customer findOrCreateForOnlineBooking(String name, String phone, String email) {
        Optional<Customer> existing = customers.findByPhone(phone);
        Customer customer = existing.orElseGet(() ->
                customers.saveAndFlush(new Customer(new CustomerProfile(name, phone, email, null, null))));
        if (customer.getEmail() == null && email != null) {
            customer.fillEmail(email);
        }
        return customer;
    }

    /**
     * Exclui os dados pessoais do cliente (LGPD) e devolve o telefone que ele tinha,
     * para que o chamador apague registros ligados ao número. Não audita: quem
     * orquestra a exclusão registra o evento.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> anonymize(Customer customer) {
        String phone = customer.getPhone();
        customer.anonymize(clock.instant());
        return Optional.ofNullable(phone);
    }

    /**
     * Pedido de descadastro recebido pelo WhatsApp. A Meta pode omitir o nono dígito
     * de celulares brasileiros; as duas formas são procuradas.
     *
     * @return o cliente cujo consentimento foi retirado, se havia algum
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Customer> revokeWhatsappConsent(String waPhone) {
        for (String candidate : phoneVariants(waPhone)) {
            Optional<Customer> found = customers.findByPhone(candidate).filter(Customer::isWhatsappOptIn);
            if (found.isPresent()) {
                found.get().setWhatsappConsent(false, null, clock.instant());
                return found;
            }
        }
        return Optional.empty();
    }

    static List<String> phoneVariants(String waPhone) {
        if (waPhone == null || !waPhone.matches("55[0-9]{10,11}")) {
            return List.of();
        }
        if (waPhone.length() == 12) {
            // 55 + DDD + 8 dígitos: o cadastro pode ter o 9 de celular.
            return List.of(waPhone, waPhone.substring(0, 4) + "9" + waPhone.substring(4));
        }
        return List.of(waPhone);
    }

    private static ApiException phoneTaken() {
        return ApiException.conflict("CUSTOMER_PHONE_TAKEN", "Já existe um cliente com este telefone.");
    }
}
