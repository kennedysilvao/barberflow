package br.com.barberflow.whatsapp;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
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

/**
 * Dados do WhatsApp da barbearia atual (contexto de tenant): situação da
 * integração, modelos de mensagem e registro de envios.
 */
@Service
public class WhatsAppService {

    /** Modelo efetivo de uma finalidade (o configurado ou o nome sugerido). */
    public record TemplateView(TemplatePurpose purpose, String name, String language, String metaStatus,
                               Instant checkedAt, boolean customized) {}

    public record TemplateInput(String name, String language) {}

    private final WhatsAppIntegrationRepository integrations;
    private final WhatsAppTemplateRepository templates;
    private final WhatsAppMessageRepository messages;
    private final AuditService audit;
    private final WhatsAppConversationRepository conversations;

    public WhatsAppService(WhatsAppIntegrationRepository integrations, WhatsAppTemplateRepository templates,
                           WhatsAppMessageRepository messages, AuditService audit,
                           WhatsAppConversationRepository conversations) {
        this.conversations = conversations;
        this.integrations = integrations;
        this.templates = templates;
        this.messages = messages;
        this.audit = audit;
    }

    /** Exclusão de dados do cliente: apaga o registro da última mensagem recebida do número. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void forgetContact(Collection<String> phones) {
        if (!phones.isEmpty()) {
            conversations.deleteByPhoneIn(phones);
        }
    }

    @Transactional(readOnly = true)
    public Optional<WhatsAppIntegration> integration() {
        return integrations.findFirstBy().filter(i -> i.getStatus() != IntegrationStatus.DISCONNECTED);
    }

    /** Se novas notificações devem entrar na fila (integração já validada ao menos uma vez). */
    @Transactional(readOnly = true)
    public boolean acceptsNotifications() {
        return integrations.findFirstBy().map(WhatsAppIntegration::acceptsNotifications).orElse(false);
    }

    @Transactional(readOnly = true)
    public List<TemplateView> templates() {
        Map<TemplatePurpose, WhatsAppTemplate> stored = storedTemplates();
        return Arrays.stream(TemplatePurpose.values()).map(p -> view(p, stored.get(p))).toList();
    }

    @Transactional(readOnly = true)
    public TemplateView template(TemplatePurpose purpose) {
        return view(purpose, templates.findByPurpose(purpose).orElse(null));
    }

    @Transactional
    public List<TemplateView> updateTemplates(Map<TemplatePurpose, TemplateInput> input) {
        if (!input.keySet().containsAll(EnumSet.allOf(TemplatePurpose.class))) {
            throw ApiException.unprocessable("INVALID_TEMPLATES", "Informe os modelos das quatro mensagens.");
        }
        Map<TemplatePurpose, WhatsAppTemplate> stored = storedTemplates();
        input.forEach((purpose, value) -> {
            WhatsAppTemplate template = stored.get(purpose);
            if (template == null) {
                templates.save(new WhatsAppTemplate(purpose, value.name(), value.language()));
            } else {
                template.update(value.name(), value.language());
            }
        });
        audit.record("WHATSAPP_TEMPLATES_UPDATED", "whatsapp_template", null, null);
        templates.flush();
        return templates();
    }

    /** Grava o status de cada modelo informado pela Meta (cria a linha com o nome sugerido se preciso). */
    @Transactional
    void recordTemplateStatuses(Map<TemplatePurpose, String> statuses, Instant now) {
        Map<TemplatePurpose, WhatsAppTemplate> stored = storedTemplates();
        statuses.forEach((purpose, status) -> {
            WhatsAppTemplate template = stored.get(purpose);
            if (template == null) {
                template = templates.save(new WhatsAppTemplate(purpose, purpose.defaultName(),
                        TemplatePurpose.DEFAULT_LANGUAGE));
            }
            template.recordCheck(status, now);
        });
    }

    /** Situação dos envios referentes às notificações informadas. */
    @Transactional(readOnly = true)
    public Map<UUID, WhatsAppMessage> messagesFor(Collection<UUID> referenceIds) {
        if (referenceIds.isEmpty()) {
            return Map.of();
        }
        return messages.findAllByReferenceIdIn(referenceIds).stream()
                .collect(Collectors.toMap(WhatsAppMessage::getReferenceId, Function.identity()));
    }

    @Transactional(readOnly = true)
    public Page<WhatsAppMessage> recentFailures(Instant since, Pageable pageable) {
        return messages.findAllByStatusInAndCreatedAtAfterOrderByCreatedAtDesc(
                EnumSet.of(MessageStatus.ERROR, MessageStatus.FAILED), since, pageable);
    }

    private Map<TemplatePurpose, WhatsAppTemplate> storedTemplates() {
        Map<TemplatePurpose, WhatsAppTemplate> map = new EnumMap<>(TemplatePurpose.class);
        templates.findAllBy().forEach(t -> map.put(t.getPurpose(), t));
        return map;
    }

    private static TemplateView view(TemplatePurpose purpose, WhatsAppTemplate stored) {
        if (stored == null) {
            return new TemplateView(purpose, purpose.defaultName(), TemplatePurpose.DEFAULT_LANGUAGE, null, null, false);
        }
        return new TemplateView(purpose, stored.getName(), stored.getLanguage(), stored.getMetaStatus(),
                stored.getCheckedAt(), true);
    }

    /** Retenção (contexto de sistema): registros de envio e janelas de conversa antigos. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int purgeMessagesBefore(Instant cutoff) {
        return messages.deleteOlderThan(cutoff);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public int purgeConversationsBefore(Instant cutoff) {
        return conversations.deleteInactiveBefore(cutoff);
    }
}
