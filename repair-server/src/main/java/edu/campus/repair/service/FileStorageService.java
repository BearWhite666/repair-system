package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.entity.FileAttachment;
import edu.campus.repair.mapper.FileAttachmentMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import static edu.campus.repair.service.ReportService.require;

/** 受控存储临时附件，公开接口不返回磁盘路径。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FileStorageService {
    static final int LIMIT = 5 * 1024 * 1024;
    private static final Map<String, String> TYPES = Map.of("jpg", "image/jpeg", "jpeg", "image/jpeg",
            "png", "image/png", "webp", "image/webp", "mp4", "video/mp4");
    private final FileAttachmentMapper files;
    private final Clock clock;
    private final TransactionTemplate transactions;
    @Value("${report.storage:${user.home}/.repair/attachments}")
    private Path root;

    /** 按文件签名确认真实类型。 */
    static boolean matches(String mime, byte[] data) {
        String header = HexFormat.of().formatHex(data, 0, Math.min(data.length, 12));
        return switch (mime) {
            case "image/jpeg" -> header.startsWith("ffd8ff");
            case "image/png" -> header.startsWith("89504e470d0a1a0a");
            case "image/webp" -> header.startsWith("52494646") && header.startsWith("57454250", 16);
            case "video/mp4" -> header.startsWith("66747970", 8);
            default -> false;
        };
    }

    /** 保存文件后写元数据，数据库失败时补偿清理。 */
    public Map<String, String> upload(long uid, MultipartFile part) throws IOException {
        require(!part.isEmpty(), "FILE_EMPTY", "文件为空");
        require(part.getSize() <= LIMIT, "FILE_TOO_LARGE", "单个文件不得超过 5 MiB");
        String name = String.valueOf(part.getOriginalFilename()).replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String mime = dot > 0 ? TYPES.get(name.substring(dot + 1).toLowerCase(Locale.ROOT)) : null;
        require(mime != null && name.length() <= 255, "FILE_TYPE_NOT_ALLOWED", "文件名或格式不支持");
        byte[] data = part.getBytes();
        require(mime.equalsIgnoreCase(part.getContentType()) && matches(mime, data), "FILE_CONTENT_MISMATCH", "文件内容与格式不符");
        FileAttachment file = new FileAttachment();
        file.setOwnerId(uid);
        file.setStorageKey(UUID.randomUUID().toString());
        file.setOriginalName(name);
        file.setMime(mime);
        file.setSizeBytes(data.length);
        file.setCreatedAt(clock.instant());
        file.setExpiresAt(file.getCreatedAt().plus(24, ChronoUnit.HOURS));
        Files.createDirectories(root);
        Path target = root.resolve(file.getStorageKey());
        Files.write(target, data, StandardOpenOption.CREATE_NEW);
        try {
            files.insert(file);
        } catch (RuntimeException ex) {
            Files.deleteIfExists(target);
            throw ex;
        }
        return Map.of("id", file.getId().toString(), "url", "/api/files/" + file.getId());
    }

    /** 文件内容与响应元数据。 */
    public record Content(byte[] bytes, String mime, String tag) { }

    /** 未指派的新单仅本人和绑定后的管理员可以读取。 */
    public Content read(long id, CurrentUser user) throws IOException {
        FileAttachment file = files.find(id);
        if (file == null || file.getExpiresAt() != null && !file.getExpiresAt().isAfter(clock.instant())) {
            throw new BizException(BizCode.NOT_FOUND, "FILE_NOT_FOUND", "附件不存在或已过期");
        }
        boolean assigned = file.getTicketId() != null && user.roles().contains("WORKER")
                && Long.valueOf(user.id()).equals(files.assignee(file.getTicketId()));
        if (file.getOwnerId() != user.id() && !("BOUND".equals(file.getState()) && (user.roles().contains("ADMIN") || assigned))) {
            throw new BizException(BizCode.FORBIDDEN, "FILE_FORBIDDEN", "无权查看附件");
        }
        return new Content(Files.readAllBytes(root.resolve(file.getStorageKey())), file.getMime(), file.getStorageKey());
    }

    /** 删除本人尚未绑定的附件。 */
    public void delete(long id, long uid) {
        FileAttachment file = files.find(id);
        if (file != null) {
            if (file.getOwnerId() != uid) {
                throw new BizException(BizCode.FORBIDDEN, "FILE_FORBIDDEN", "无权删除附件");
            }
            require("TEMP".equals(file.getState()), "FILE_BOUND", "已绑定的附件不能删除");
            remove(file);
        }
    }

    /** 物理删除失败时回滚，保留重试记录。 */
    private void remove(FileAttachment file) {
        transactions.executeWithoutResult(tx -> {
            if (files.remove(file.getId()) == 1) {
                try {
                    Files.deleteIfExists(root.resolve(file.getStorageKey()));
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            } else {
                require(files.find(file.getId()) == null, "FILE_BOUND", "已绑定的附件不能删除");
            }
        });
    }

    /** 定时回收未提交的过期文件。 */
    @Scheduled(fixedDelay = 3600000, initialDelay = 60000)
    public void expire() {
        for (FileAttachment file : files.expired(clock.instant())) {
            try {
                remove(file);
            } catch (UncheckedIOException | BizException ex) {
                log.warn("附件清理待重试 id={}", file.getId());
            }
        }
    }
}
