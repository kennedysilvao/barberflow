package br.com.barberflow.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    Optional<PasswordResetToken> findByTokenHash(byte[] tokenHash);

    /** Invalida tokens anteriores do usuário (apenas o mais recente vale). */
    @Modifying
    @Query("delete from PasswordResetToken t where t.userId = :userId")
    void deleteAllByUserId(UUID userId);
}
