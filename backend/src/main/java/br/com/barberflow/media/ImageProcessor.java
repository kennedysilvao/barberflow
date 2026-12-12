package br.com.barberflow.media;

import br.com.barberflow.shared.error.ApiException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.http.HttpStatus;

/**
 * Valida e re-codifica imagens enviadas pelos usuários.
 *
 * <ul>
 *   <li>Aceita apenas PNG e JPEG, identificados pelo conteúdo (assinatura), não
 *       pelo nome ou Content-Type informado. SVG não é aceito (pode conter script).</li>
 *   <li>Lê as dimensões antes de decodificar, recusando imagens gigantes
 *       (proteção contra "bombas" de descompressão).</li>
 *   <li>Re-codifica a imagem: descarta metadados (EXIF com localização, por
 *       exemplo) e qualquer conteúdo extra anexado ao arquivo, e reduz o tamanho
 *       para uso na web.</li>
 * </ul>
 */
public final class ImageProcessor {

    public record ProcessedImage(String contentType, byte[] data, int width, int height) {}

    static final int MAX_INPUT_BYTES = 5 * 1024 * 1024;
    private static final int MAX_SOURCE_SIDE = 8000;
    private static final long MAX_SOURCE_PIXELS = 40_000_000L;
    private static final int MAX_OUTPUT_BYTES = 2 * 1024 * 1024;

    private ImageProcessor() {}

    /**
     * @param maxSide maior lado da imagem resultante, em pixels (imagens menores
     *                não são ampliadas)
     */
    public static ProcessedImage process(byte[] input, int maxSide) {
        if (input == null || input.length == 0) {
            throw invalid("Envie um arquivo de imagem.");
        }
        if (input.length > MAX_INPUT_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE",
                    "O arquivo é grande demais. Envie uma imagem de até 5 MB.");
        }
        if (!isPng(input) && !isJpeg(input)) {
            throw invalid("Formato não suportado. Envie uma imagem PNG ou JPEG.");
        }
        BufferedImage source = decode(input);
        BufferedImage resized = resize(source, maxSide);
        boolean keepAlpha = resized.getColorModel().hasAlpha();
        byte[] data = keepAlpha ? encodePng(resized) : encodeJpeg(resized);
        if (data.length > MAX_OUTPUT_BYTES) {
            throw invalid("Não foi possível reduzir a imagem. Envie uma imagem menor.");
        }
        return new ProcessedImage(keepAlpha ? "image/png" : "image/jpeg", data, resized.getWidth(), resized.getHeight());
    }

    static boolean isPng(byte[] b) {
        return b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
    }

    static boolean isJpeg(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private static BufferedImage decode(byte[] input) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw invalid("Não foi possível ler a imagem.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w <= 0 || h <= 0 || w > MAX_SOURCE_SIDE || h > MAX_SOURCE_SIDE || (long) w * h > MAX_SOURCE_PIXELS) {
                    throw invalid("Imagem com dimensões muito grandes. Use no máximo 8000 × 8000 pixels.");
                }
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw invalid("Não foi possível ler a imagem.");
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException api) {
                throw api;
            }
            throw invalid("Não foi possível ler a imagem. Verifique se o arquivo não está corrompido.");
        }
    }

    private static BufferedImage resize(BufferedImage source, int maxSide) {
        int w = source.getWidth();
        int h = source.getHeight();
        double scale = Math.min(1.0, (double) maxSide / Math.max(w, h));
        int tw = Math.max(1, (int) Math.round(w * scale));
        int th = Math.max(1, (int) Math.round(h * scale));
        boolean alpha = source.getColorModel().hasAlpha();
        BufferedImage target = new BufferedImage(tw, th, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(source, 0, 0, tw, th, null);
        } finally {
            g.dispose();
        }
        return target;
    }

    private static byte[] encodePng(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", out)) {
                throw new IllegalStateException("PNG writer indisponível");
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] encodeJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.85f);
            writer.setOutput(ios);
            writer.write(null, new IIOImage(image, null, null), param);
            ios.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            writer.dispose();
        }
    }

    private static ApiException invalid(String message) {
        return ApiException.unprocessable("INVALID_IMAGE", message);
    }
}
