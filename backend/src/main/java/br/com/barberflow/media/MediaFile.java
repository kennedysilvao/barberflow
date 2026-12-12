package br.com.barberflow.media;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Imagem armazenada (logo, foto de barbeiro), já validada e re-codificada. */
@Entity
@Table(name = "media_files")
public class MediaFile extends TenantScopedEntity {

    @Column(name = "content_type", nullable = false, length = 30)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    @Column(nullable = false)
    private byte[] data;

    protected MediaFile() {}

    MediaFile(ImageProcessor.ProcessedImage image) {
        this.contentType = image.contentType();
        this.sizeBytes = image.data().length;
        this.width = image.width();
        this.height = image.height();
        this.data = image.data();
    }

    public String getContentType() { return contentType; }
    public int getSizeBytes() { return sizeBytes; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public byte[] getData() { return data; }
}
