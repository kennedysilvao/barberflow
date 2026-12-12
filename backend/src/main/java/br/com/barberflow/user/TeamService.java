package br.com.barberflow.user;

import br.com.barberflow.shared.error.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamService {

    private final TenantUserRepository memberships;

    public TeamService(TenantUserRepository memberships) {
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public List<TenantUser> list() {
        return memberships.findAllWithUser();
    }

    /** Membros de outra barbearia resultam em 404 (o filtro de tenant os torna invisíveis). */
    @Transactional(readOnly = true)
    public TenantUser get(UUID id) {
        return memberships.findWithUserById(id).orElseThrow(() -> ApiException.notFound("Membro da equipe"));
    }
}
