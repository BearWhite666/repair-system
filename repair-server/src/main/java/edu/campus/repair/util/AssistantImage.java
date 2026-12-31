package edu.campus.repair.util;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** 图片只在内存验证、缩放与重编码，原始元数据不进入模型。 */
public final class AssistantImage {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_SIDE = 4096;
    private static final String PREFIX = "data:image/jpeg;base64,";

    /** 禁止实例化工具类。 */
    private AssistantImage() { }

    /** 接受最多三张浏览器转换的 JPEG；不访问 URL 或文件。 */
    public static List<String> sanitize(List<String> images) {
        if (images == null) {
            return List.of();
        }
        if (images.size() > 3) {
            throw invalid();
        }
        return images.stream().map(AssistantImage::sanitizeOne).toList();
    }

    /** 先校验编码与像素边界，再在内存创建可外发的有限尺寸副本。 */
    private static String sanitizeOne(String image) {
        if (image == null || !image.startsWith(PREFIX) || image.length() > PREFIX.length() + 4 * ((MAX_BYTES + 2) / 3)) {
            throw invalid();
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(image.substring(PREFIX.length()));
            if (bytes.length < 4 || bytes.length > MAX_BYTES || bytes[0] != (byte) 0xff || bytes[1] != (byte) 0xd8) {
                throw invalid();
            }
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) {
                    throw invalid();
                }
                var reader = readers.next();
                try {
                    reader.setInput(stream, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (!"JPEG".equalsIgnoreCase(reader.getFormatName()) || width < 1 || height < 1
                            || width > MAX_SIDE || height > MAX_SIDE || (long) width * height > 12000000L) {
                        throw invalid();
                    }
                    return encode(reader.read(0));
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw invalid();
        }
    }

    /** 新建像素缓冲而非复用输入元数据，限制外发尺寸。 */
    private static String encode(BufferedImage source) throws IOException {
        double ratio = Math.min(1.0, 1280.0 / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) (source.getWidth() * ratio));
        int height = Math.max(1, (int) (source.getHeight() * ratio));
        var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        try (var stream = new javax.imageio.stream.MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(output, "jpeg", stream)) {
                throw invalid();
            }
        }
        return PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    /** 固定错误，不回显图片或内部解码异常。 */
    private static BizException invalid() {
        return new BizException(BizCode.VALIDATION, "ASSISTANT_IMAGE_INVALID", "诊断图片格式或大小无效");
    }
}
