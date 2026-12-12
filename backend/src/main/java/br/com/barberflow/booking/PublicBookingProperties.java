package br.com.barberflow.booking;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limites das rotas públicas (por instância; ver docs/security.md).
 *
 * @param browsePerIp     consultas (página, horários, imagens) por IP na janela {@code browseWindow}
 * @param bookingsPerIp   marcações por IP na janela {@code bookingWindow}
 * @param bookingsPerPhone marcações por telefone e barbearia na janela {@code bookingWindow}
 * @param lookupsPerIp    consultas/cancelamentos pelo link de gestão por IP na janela {@code lookupWindow}
 */
@ConfigurationProperties("app.public-booking")
public record PublicBookingProperties(int browsePerIp, Duration browseWindow, int bookingsPerIp,
                                      int bookingsPerPhone, Duration bookingWindow, int lookupsPerIp,
                                      Duration lookupWindow) {}
