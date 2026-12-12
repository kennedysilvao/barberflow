package br.com.barberflow.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.support.TestImages;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ImageProcessorTest {

    @Test
    void downscalesKeepingAspectRatio() {
        ImageProcessor.ProcessedImage out = ImageProcessor.process(TestImages.jpeg(2000, 1000), 512);
        assertThat(out.contentType()).isEqualTo("image/jpeg");
        assertThat(out.width()).isEqualTo(512);
        assertThat(out.height()).isEqualTo(256);
    }

    @Test
    void doesNotUpscaleSmallImages() {
        ImageProcessor.ProcessedImage out = ImageProcessor.process(TestImages.png(100, 80, false), 512);
        assertThat(out.width()).isEqualTo(100);
        assertThat(out.height()).isEqualTo(80);
    }

    @Test
    void keepsTransparencyAsPng() {
        assertThat(ImageProcessor.process(TestImages.png(50, 50, true), 512).contentType()).isEqualTo("image/png");
    }

    @Test
    void stripsMetadataAndAppendedContent() {
        assertThat(TestImages.contains(ImageProcessor.process(TestImages.jpegWithExif(300, 300, "LAT-23.5"), 512).data(),
                "LAT-23.5")).isFalse();

        byte[] png = TestImages.png(40, 40, false);
        byte[] payload = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
        byte[] polyglot = Arrays.copyOf(png, png.length + payload.length);
        System.arraycopy(payload, 0, polyglot, png.length, payload.length);
        assertThat(TestImages.contains(ImageProcessor.process(polyglot, 512).data(), "<script>")).isFalse();
    }

    @Test
    void rejectsByContentNotByName() {
        byte[] gif = "GIF89a....".getBytes(StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> ImageProcessor.process(gif, 512))
                .isInstanceOf(ApiException.class).hasMessageContaining("PNG ou JPEG");

        byte[] truncated = Arrays.copyOf(TestImages.png(40, 40, false), 30);
        assertThatThrownBy(() -> ImageProcessor.process(truncated, 512)).isInstanceOf(ApiException.class);
    }
}
