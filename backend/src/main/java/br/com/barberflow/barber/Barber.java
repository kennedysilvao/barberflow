package br.com.barberflow.barber;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Profissional que atende na barbearia e tem agenda própria. O vínculo com um
 * usuário da equipe ({@code memberId}) é opcional: sem ele, o barbeiro existe
 * apenas na agenda, sem acesso ao painel.
 */
@Entity
@Table(name = "barbers")
public class Barber extends TenantScopedEntity {

    @Column(name = "tenant_user_id")
    private UUID memberId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 13)
    private String phone;

    @Column(length = 254)
    private String email;

    @Column(length = 500)
    private String bio;

    @Column(name = "photo_media_id")
    private UUID photoMediaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BarberStatus status = BarberStatus.ACTIVE;

    protected Barber() {}

    public Barber(BarberProfile profile, UUID memberId) {
        update(profile, memberId);
    }

    public void update(BarberProfile profile, UUID memberId) {
        this.name = profile.name();
        this.phone = profile.phone();
        this.email = profile.email();
        this.bio = profile.bio();
        this.memberId = memberId;
    }

    public void changeStatus(BarberStatus status) {
        this.status = status;
    }

    /** @return o ID da foto anterior (para remoção), ou nulo. */
    public UUID replacePhoto(UUID mediaId) {
        UUID previous = this.photoMediaId;
        this.photoMediaId = mediaId;
        return previous;
    }

    void linkMember(UUID memberId) {
        this.memberId = memberId;
    }

    public boolean isActive() {
        return status == BarberStatus.ACTIVE;
    }

    public UUID getMemberId() { return memberId; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getBio() { return bio; }
    public UUID getPhotoMediaId() { return photoMediaId; }
    public BarberStatus getStatus() { return status; }
}
