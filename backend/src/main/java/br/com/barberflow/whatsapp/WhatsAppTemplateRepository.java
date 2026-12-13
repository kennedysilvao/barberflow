package br.com.barberflow.whatsapp;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WhatsAppTemplateRepository extends JpaRepository<WhatsAppTemplate, UUID> {

    List<WhatsAppTemplate> findAllBy();

    Optional<WhatsAppTemplate> findByPurpose(TemplatePurpose purpose);
}
