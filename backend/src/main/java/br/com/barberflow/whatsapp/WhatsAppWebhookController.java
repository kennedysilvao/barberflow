package br.com.barberflow.whatsapp;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Endpoint público chamado pela Meta (sem sessão; protegido pela assinatura). */
@RestController
@RequestMapping("/api/webhooks/whatsapp")
@Tag(name = "Webhooks")
public class WhatsAppWebhookController {

    private final WhatsAppWebhookService webhooks;

    public WhatsAppWebhookController(WhatsAppWebhookService webhooks) {
        this.webhooks = webhooks;
    }

    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(summary = "Verificação da URL do webhook pela Meta")
    public ResponseEntity<String> verify(@RequestParam(name = "hub.mode", required = false) String mode,
                                         @RequestParam(name = "hub.verify_token", required = false) String token,
                                         @RequestParam(name = "hub.challenge", required = false) String challenge) {
        return webhooks.verify(mode, token, challenge)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(403).body("Forbidden"));
    }

    @PostMapping(consumes = MediaType.ALL_VALUE)
    @Operation(summary = "Eventos da Cloud API (status de entrega e mensagens recebidas)")
    public ResponseEntity<Void> receive(@RequestBody(required = false) byte[] body,
                                        @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature) {
        webhooks.handle(body, signature);
        return ResponseEntity.ok().build();
    }
}
