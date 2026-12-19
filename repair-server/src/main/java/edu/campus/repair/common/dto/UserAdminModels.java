package edu.campus.repair.common.dto;

import java.util.List;

/** Typed transport contracts for administrator user management. */
public final class UserAdminModels {
    private UserAdminModels() { }

    /** Input for account creation or profile editing; the identifier is server-assigned. */
    public record Edit(String username, String displayName, String phone, String building, String role,
                       String status, Integer version, String personType, Integer startYear,
                       String orgCode, String sourcePersonKey, String department, String employeeNo, String initialPassword,
                       String currentOrgCode, String buildingCode, Boolean clearBuilding) {
        public Edit(String username, String displayName, String phone, String building, String role,
                    String status, Integer version, String personType, Integer startYear,
                    String orgCode, String sourcePersonKey, String department, String employeeNo, String initialPassword) {
            this(username, displayName, phone, building, role, status, version, personType, startYear,
                    orgCode, sourcePersonKey, department, employeeNo, initialPassword, null, null, null);
        }
    }

    /** Request to modify the enabled state. */
    public record Status(String status, Integer version) { }

    /** An optimistic version for a password reset. */
    public record Version(Integer version) { }

    /** Confirmation of a reset; never contains a password. */
    public record Reset(int version, boolean mustChangePassword) { }

    /** An administrator-safe account projection. */
    public record User(String id, String employeeNo, String username, String displayName, String phone,
                       String department, String building, String status, String role, int version,
                       boolean mustChangePassword, String personType, Integer startYear, String orgCode,
                       java.time.Instant lastLoginAt, String currentOrgCode, String buildingCode) { }

    /** A school-provided organization code and its authoritative parent college. */
    public record Organization(String orgCode, String collegeId, String collegeName, String departmentName, String personType) { }

    /** An enabled leaf in the school-managed location directory. */
    public record BuildingOption(String buildingCode, String campusName, String zoneName, String buildingName) { }

    /** Bounded request audit metadata; it contains no credentials. */
    public record Actor(long userId, String ip, String userAgent, String traceId) { }

    /** One durable import task projection, without file contents. */
    public record Job(String id, String status, int total, int processed, int success, int failed,
                      int unprocessed, String traceId) { }

    /** A non-sensitive CSV row result. */
    public record Row(int line, String status, String code, String employeeNo) { }

    /** A view over import progress and its current page of row results. */
    public record ImportPage(Job job, List<Row> rows) { }

    /** Event for consumers that need to recheck dispatch eligibility after commit. */
    public record EligibilityChanged(long userId) { }
}
