package br.com.barberflow.media;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/media")
@Tag(name = "Imagens")
@PreAuthorize("hasAnyRole('OWNER', 'MANAGER', 'BARBER')")
public class MediaController {

    private final MediaService media;

    public MediaController(MediaService media) {
        this.media = media;
    }

    /**
     * Entrega a imagem com o tipo validado no upload. Cada envio gera um novo ID,
     * por isso o conteúdo de um ID nunca muda e pode ficar em cache.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Imagem (logo ou foto) da barbearia atual")
    public ResponseEntity<byte[]> get(@PathVariable UUID id) {
        MediaFile file = media.get(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable())
                .header("Content-Disposition", "inline")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(file.getData());
    }
}
