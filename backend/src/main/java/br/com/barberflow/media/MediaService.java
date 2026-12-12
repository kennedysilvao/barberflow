package br.com.barberflow.media;

import br.com.barberflow.shared.error.ApiException;
import java.io.IOException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Armazena e entrega imagens do tenant atual. */
@Service
public class MediaService {

    /** Tamanho máximo do maior lado, por uso. */
    public enum ImageUse {
        LOGO(512),
        PHOTO(512);

        private final int maxSide;

        ImageUse(int maxSide) {
            this.maxSide = maxSide;
        }
    }

    private final MediaFileRepository files;

    public MediaService(MediaFileRepository files) {
        this.files = files;
    }

    /** Valida, re-codifica e grava a imagem na transação do chamador. */
    @Transactional(propagation = Propagation.MANDATORY)
    public MediaFile store(MultipartFile upload, ImageUse use) {
        byte[] bytes;
        try {
            if (upload == null || upload.isEmpty()) {
                throw ApiException.unprocessable("INVALID_IMAGE", "Envie um arquivo de imagem.");
            }
            bytes = upload.getBytes();
        } catch (IOException e) {
            throw ApiException.unprocessable("INVALID_IMAGE", "Não foi possível ler o arquivo enviado.");
        }
        return files.save(new MediaFile(ImageProcessor.process(bytes, use.maxSide)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(UUID id) {
        if (id != null) {
            files.findById(id).ifPresent(files::delete);
        }
    }

    /** Imagens de outra barbearia são invisíveis (404). */
    @Transactional(readOnly = true)
    public MediaFile get(UUID id) {
        return files.findById(id).orElseThrow(() -> ApiException.notFound("Imagem"));
    }

    public static String url(UUID mediaId) {
        return mediaId == null ? null : "/api/media/" + mediaId;
    }
}
