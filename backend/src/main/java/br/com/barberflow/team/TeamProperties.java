package br.com.barberflow.team;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param invitationTtl validade do link de convite */
@ConfigurationProperties("app.team")
public record TeamProperties(Duration invitationTtl) {}
