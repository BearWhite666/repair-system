package edu.campus.repair.entity;

import java.time.Instant;
import lombok.Data;

/** 工单建单与回执字段。 */
@Data
public class Ticket {
    private Long id;
    private String ticketNo;
    private String status;
    private String priority;
    private String source;
    private Instant createdAt;
    private Instant slaDeadline;
    private String requestHash;
}
