package edu.campus.repair.service;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.SelfProfileService.Avatar;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** 检查真实图片并重编码为有界头像，避免存入上传元数据和附带内容。 */
@Component
public class ProfileAvatarImage {
    private static final int INPUT_LIMIT = 2 * 1024 * 1024;
    private static final int INPUT_DIMENSION = 4096;
    private static final int INPUT_PIXELS = 12_000_000;
    private static final int OUTPUT_DIMENSION = 512;

    /** 在解码前验证尺寸，输出仅包含 JPEG 或 PNG 像素。 */
    public Avatar normalize(MultipartFile part) {
        if (part == null || part.isEmpty() || part.getSize() > INPUT_LIMIT) {
            throw new BizException(BizCode.VALIDATION, "PROFILE_AVATAR_SIZE", "请选择不超过 2 MiB 的头像图片");
        }
        String mime = part.getContentType();
        boolean png = "image/png".equalsIgnoreCase(mime);
        if (!png && !"image/jpeg".equalsIgnoreCase(mime)) {
            throw invalid();
        }
        String format = png ? "PNG" : "JPEG";
        try {
            byte[] data = part.getBytes();
            if (data.length > INPUT_LIMIT || !FileStorageService.matches(png ? "image/png" : "image/jpeg", data)) {
                throw invalid();
            }
            return new Avatar(png ? "image/png" : "image/jpeg", encode(decode(data, format), format, png));
        } catch (IOException | IllegalArgumentException ex) {
            throw invalid();
        }
    }

    /** 先读取头部限制像素数量，并按头像所需尺寸采样解码。 */
    private BufferedImage decode(byte[] data, String format) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalid();
            }
            var reader = readers.next();
            try {
                if (!format.equalsIgnoreCase(reader.getFormatName())) {
                    throw invalid();
                }
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > INPUT_DIMENSION || height > INPUT_DIMENSION
                        || (long) width * height > INPUT_PIXELS) {
                    throw new BizException(BizCode.VALIDATION, "PROFILE_AVATAR_DIMENSIONS", "头像图片尺寸过大");
                }
                ImageReadParam settings = reader.getDefaultReadParam();
                int sample = Math.max(1, Math.max(width, height) / OUTPUT_DIMENSION);
                settings.setSourceSubsampling(sample, sample, 0, 0);
                return reader.read(0, settings);
            } finally {
                reader.dispose();
            }
        }
    }

    /** 输出安全的有限尺寸画像；转换像素而不沿用源图元数据。 */
    private byte[] encode(BufferedImage source, String format, boolean png) throws IOException {
        double ratio = Math.min(1.0, (double) OUTPUT_DIMENSION / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        BufferedImage target = new BufferedImage(width, height, png ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        try (var out = new ByteArrayOutputStream(); var output = new MemoryCacheImageOutputStream(out)) {
            if (!ImageIO.write(target, format, output)) {
                throw invalid();
            }
            output.flush();
            return out.toByteArray();
        }
    }

    /** 统一拒绝媒体类型伪装与无法解码的文件。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "PROFILE_AVATAR_INVALID", "头像必须是有效的 JPEG 或 PNG 图片");
    }
}
