package br.com.barberflow.whatsapp;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WhatsAppConversationRepository extends JpaRepository<WhatsAppConversation, UUID> {

    Optional<WhatsAppConversation> findByPhone(String phone);

    /** Exclusão de dados do cliente: esquece a janela de conversa do número. */
    @Modifying
    @Query("delete from WhatsAppConversation c where c.phone in :phones")
    int deleteByPhoneIn(@Param("phones") Collection<String> phones);

    /** Retenção (contexto de sistema). */
    @Modifying
    @Query("delete from WhatsAppConversation c where c.lastInboundAt < :cutoff")
    int deleteInactiveBefore(@Param("cutoff") Instant cutoff);
}
