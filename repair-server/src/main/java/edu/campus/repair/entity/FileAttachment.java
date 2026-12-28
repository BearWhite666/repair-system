package edu.campus.repair.entity;

import java.time.Instant;
import lombok.Data;

/** 私有附件元数据。 */
@Data
public class FileAttachment {
    private Long id;
    private long ownerId;
    private Long ticketId;
    private String storageKey;
    private String originalName;
    private String mime;
    private int sizeBytes;
    private String state;
    private String stage;
    private Long repairLogId;
    private Integer repairVersion;
    private Instant createdAt;
    private Instant expiresAt;
}
