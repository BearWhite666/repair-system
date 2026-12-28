package edu.campus.repair.common.dto;

import java.time.Instant;

/** Contracts for the isolated duty workflow. */
public final class EmergencyModels {
    /** Match only an explicit incident identifier or a reporter-owned ticket. */
    public record Submission(String eventKey, Long ticketId, ReportModels.Form form, String description) { }

    /** A version is required even for a claim. */
    public record Decision(Integer version, String outcome, String reason) { }

    /** No reporter identity or contact fields are part of the routing contract. */
    public record Signal(long category, String categoryName, String description) { }

    /** Only HAZARD and REVIEW are valid outcomes. */
    public record Result(String route, String summary) { }

    /** Test fixtures supply deterministic results. */
    public interface Simulator {
        /** Return a simulated decision without accessing any network service. */
        Result classify(Signal signal);

        /** Controlled time for deadline tests. */
        Instant now();
    }
}
