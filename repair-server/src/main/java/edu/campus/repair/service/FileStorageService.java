package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.entity.FileAttachment;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.TicketChatMapper;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
    private final TicketChatMapper chats;
    private final ProductionEmergencyMapper emergencies;
    private final EmergencyNoticeAccess emergencyAccess;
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
        return upload(uid, null, null, null, part);
    }

    /** 聊天只收图片，调用者须已持有工单锁及当前发送许可。 */
    public Map<String, String> uploadChat(long uid, long ticket, MultipartFile part) throws IOException {
        return upload(uid, ticket, null, "CHAT_TEMP", part);
    }

    /** 维修完成现场照片绑定当前工作版本，调用者先在工单锁内校验当前负责人。 */
    public Map<String, String> uploadRepair(long uid, long ticket, int version, MultipartFile part) throws IOException {
        return upload(uid, ticket, version, "REPAIR_TEMP", part);
    }

    /** 当前实际协办人独立暂存图片，不与负责人完工证明混用。 */
    public Map<String, String> uploadCollaboration(long uid, long ticket, int version, MultipartFile part) throws IOException {
        return upload(uid, ticket, version, "COLLAB_TEMP", part);
    }

    /** 返工照片仅允许原报修人从待确认轮次上传。 */
    public Map<String, String> uploadRework(long uid, long ticket, int version, MultipartFile part) throws IOException {
        return upload(uid, ticket, version, "REWORK_TEMP", part);
    }

    /** 暂存同一原始工单的险情图片，尚不对核查方开放。 */
    public Map<String, String> uploadEmergency(long uid, long ticket, MultipartFile part) throws IOException {
        return upload(uid, ticket, null, "EMERGENCY_TEMP", part);
    }

    /** 临时附件目的在写入时确定，不能被其他工单或报修流程冒用。 */
    private Map<String, String> upload(long uid, Long ticket, Integer repairVersion, String stage, MultipartFile part) throws IOException {
        require(!part.isEmpty(), "FILE_EMPTY", "文件为空");
        require(part.getSize() <= LIMIT, "FILE_TOO_LARGE", "单个文件不得超过 5 MiB");
        String name = String.valueOf(part.getOriginalFilename()).replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String mime = dot > 0 ? TYPES.get(name.substring(dot + 1).toLowerCase(Locale.ROOT)) : null;
        require(mime != null && name.length() <= 255 && (ticket == null || mime.startsWith("image/")),
                "FILE_TYPE_NOT_ALLOWED", "文件名或格式不支持");
        byte[] data = part.getBytes();
        require(mime.equalsIgnoreCase(part.getContentType()) && matches(mime, data), "FILE_CONTENT_MISMATCH", "文件内容与格式不符");
        FileAttachment file = new FileAttachment();
        file.setOwnerId(uid);
        if (ticket != null) {
            file.setTicketId(ticket);
            file.setStage(stage);
            file.setRepairVersion(repairVersion);
        }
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
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                /** 若数据库事务未提交，删除本轮新写的孤立磁盘文件。 */
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        try {
                            Files.deleteIfExists(target);
                        } catch (IOException ex) {
                            log.warn("回滚后临时文件待清理 id={}", file.getId(), ex);
                        }
                    }
                }
            });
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
        if ("CHAT".equals(file.getStage()) || "CHAT_TEMP".equals(file.getStage())) {
            requireChatFile(file, user);
        } else if ("REPAIR".equals(file.getStage()) || "REPAIR_TEMP".equals(file.getStage())
                || "REWORK".equals(file.getStage()) || "REWORK_TEMP".equals(file.getStage())
                || "COLLABORATION".equals(file.getStage()) || "COLLAB_TEMP".equals(file.getStage())) {
            requireRepairFile(file, user);
        } else if ("EMERGENCY".equals(file.getStage()) || "EMERGENCY_TEMP".equals(file.getStage())) {
            requireEmergencyFile(file, user);
        } else {
            boolean assigned = file.getTicketId() != null && user.hasRole("WORKER")
                    && (Long.valueOf(user.id()).equals(files.assignee(file.getTicketId()))
                    || "CREATE".equals(file.getStage()) && files.collaborator(file.getTicketId(), user.id()) > 0);
            if (file.getOwnerId() != user.id() && !("BOUND".equals(file.getState()) && (user.hasRole("ADMIN") || assigned))) {
                throw new BizException(BizCode.FORBIDDEN, "FILE_FORBIDDEN", "无权查看附件");
            }
        }
        return new Content(Files.readAllBytes(root.resolve(file.getStorageKey())), file.getMime(), file.getStorageKey());
    }

    /** 险情图片按本次险情的实时查看权限读取，不继承通用工单附件的权限。 */
    private void requireEmergencyFile(FileAttachment file, CurrentUser user) {
        Long ticket = file.getTicketId();
        boolean reporter = file.getOwnerId() == user.id() && user.hasRole("REPORTER");
        if (ticket != null && "EMERGENCY_TEMP".equals(file.getStage()) && "TEMP".equals(file.getState()) && reporter) {
            return;
        }
        Long incident = ticket != null && "EMERGENCY".equals(file.getStage()) && "BOUND".equals(file.getState())
                ? emergencies.photoCase(file.getId(), file.getOwnerId(), ticket) : null;
        if (incident == null || !(reporter || emergencyAccess.canRead(user, incident, ticket))) {
            throw new BizException(BizCode.FORBIDDEN, "FILE_FORBIDDEN", "无权查看附件");
        }
    }

    /** 聊天附件没有上传者或管理员通配权限，撤销参与后立即停止未来读取。 */
    private void requireChatFile(FileAttachment file, CurrentUser user) {
        Long ticket = file.getTicketId();
        boolean participant = ticket != null && !user.hasRole("ADMIN") && chats.participants(ticket).stream()
                .anyMatch(p -> p.id() == user.id() && user.hasRole(p.role()));
        boolean valid = participant && ("CHAT".equals(file.getStage()) && "BOUND".equals(file.getState())
                && chats.isChatFile(ticket, file.getId()) || "CHAT_TEMP".equals(file.getStage())
                && "TEMP".equals(file.getState()) && file.getOwnerId() == user.id());
        if (!valid) {
            throw new BizException(BizCode.FORBIDDEN, "FILE_FORBIDDEN", "无权查看附件");
        }
    }

    /** 完成证据遵守当前真实工单可读角色，历史上传者失权后不可凭所有权绕过。 */
    private void requireRepairFile(FileAttachment file, CurrentUser user) {
        Long ticket = file.getTicketId();
        boolean valid = ticket != null && (("REPAIR".equals(file.getStage()) || "REWORK".equals(file.getStage())
                || "COLLABORATION".equals(file.getStage())) && "BOUND".equals(file.getState())
                && file.getRepairLogId() != null && files.canReadRepair(ticket, file.getRepairLogId(), user.id(),
                    user.hasRole("REPORTER"), user.hasRole("WORKER"), user.hasRole("ADMIN")) == 1
                || "REPAIR_TEMP".equals(file.getStage()) && "TEMP".equals(file.getState()) && file.getOwnerId() == user.id()
                && file.getRepairVersion() != null && user.hasRole("WORKER") && !user.hasRole("ADMIN")
                && files.canReadRepairTemp(ticket, file.getRepairVersion(), user.id()) == 1
                || "COLLAB_TEMP".equals(file.getStage()) && "TEMP".equals(file.getState())
                && file.getOwnerId() == user.id() && file.getRepairVersion() != null
                && user.hasRole("WORKER") && !user.hasRole("ADMIN")
                && files.canReadCollaborationTemp(ticket, file.getRepairVersion(), user.id()) == 1);
        if (!valid) {
            throw new BizException(BizCode.FORBIDDEN, "FILE_FORBIDDEN", "无权查看附件");
        }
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
