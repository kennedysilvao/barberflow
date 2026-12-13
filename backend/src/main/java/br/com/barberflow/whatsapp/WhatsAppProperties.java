package br.com.barberflow.whatsapp;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração da plataforma para a Cloud API da Meta (ver docs/whatsapp.md).
 *
 * @param graphBaseUrl       URL da Graph API (substituível em testes por um servidor simulado)
 * @param graphApiVersion    versão da Graph API (ex.: v23.0)
 * @param appSecret          App Secret do app da Meta: valida a assinatura dos webhooks
 * @param webhookVerifyToken texto combinado com a Meta para validar a URL do webhook
 * @param connectTimeout     tempo máximo para conectar
 * @param readTimeout        tempo máximo de resposta
 */
@ConfigurationProperties("app.whatsapp")
public record WhatsAppProperties(String graphBaseUrl, String graphApiVersion, String appSecret,
                                 String webhookVerifyToken, Duration connectTimeout, Duration readTimeout) {

    public boolean webhookConfigured() {
        return appSecret != null && !appSecret.isBlank();
    }
}
