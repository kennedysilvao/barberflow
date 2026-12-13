package br.com.barberflow.whatsapp;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WhatsAppConversationRepository extends JpaRepository<WhatsAppConversation, UUID> {

    Optional<WhatsAppConversation> findByPhone(String phone);
}
