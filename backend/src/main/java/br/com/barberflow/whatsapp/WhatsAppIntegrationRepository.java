package br.com.barberflow.whatsapp;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WhatsAppIntegrationRepository extends JpaRepository<WhatsAppIntegration, UUID> {

    /** No contexto do tenant há no máximo uma linha. */
    Optional<WhatsAppIntegration> findFirstBy();

    /** Somente em contexto de sistema: o webhook identifica a barbearia pelo número. */
    Optional<WhatsAppIntegration> findByPhoneNumberId(String phoneNumberId);

    /** Somente em contexto de sistema. */
    List<WhatsAppIntegration> findAllByStatusInAndConnectedAtIsNotNull(Collection<IntegrationStatus> statuses);

    /** Somente em contexto de sistema. */
    List<WhatsAppIntegration> findAllByTenantIdIn(Collection<UUID> tenantIds);

    long countByStatus(IntegrationStatus status);

    /** Somente em contexto de sistema: integrações com token gravado (rotação da chave). */
    List<WhatsAppIntegration> findAllByAccessTokenEncryptedIsNotNull();
}
