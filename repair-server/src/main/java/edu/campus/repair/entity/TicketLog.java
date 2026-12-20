package edu.campus.repair.entity;

import java.time.Instant;

/** 建单流转事件。 */
public record TicketLog(long ticketId, long actorId, Instant createdAt, String traceId) { }
