package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.UserAdminModels.Actor;
import edu.campus.repair.common.dto.UserAdminModels.Organization;
import edu.campus.repair.common.dto.UserAdminModels.BuildingOption;
import edu.campus.repair.common.dto.UserAdminModels.User;
import edu.campus.repair.common.response.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Queries and atomic sequence operations used by user administration. */
@Repository
@RequiredArgsConstructor
public class UserAdminRepository {
    private static final String FROM = """
            FROM user_account a JOIN user_profile p ON p.user_id=a.id
            """;
    private static final String COLUMNS = """
            SELECT a.id,p.employee_no,a.username,p.display_name,p.phone,p.department,p.building,
            a.status,a.version,a.last_login_at,a.must_change_password,p.person_type,p.start_year,p.issued_org_code,p.current_org_code,p.building_code,
            (SELECT r.code FROM user_role ur JOIN `role` r ON r.id=ur.role_id WHERE ur.user_id=a.id
             ORDER BY CASE r.code WHEN 'ADMIN' THEN 0 WHEN 'WORKER' THEN 1 ELSE 2 END LIMIT 1) AS role_code
            """;
    private final JdbcClient jdbc;

    /** Return a stable, filtered page and total. */
    public PageResult<User> list(String role, String status, String keyword,
                                 String personType, String department, int page, int size) {
        String condition = """
                WHERE (:status='' OR a.status=:status)
                AND (:personType='' OR p.person_type=:personType)
                AND (:department='' OR p.department=:department)
                AND (:q='' OR a.username LIKE :pattern ESCAPE '!' OR p.display_name LIKE :pattern ESCAPE '!'
                OR p.employee_no LIKE :pattern ESCAPE '!')
                AND (:role='' OR EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                  WHERE ur.user_id=a.id AND r.code=:role))
                """;
        String pattern = "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        var params = java.util.Map.of("role", role, "status", status, "q", keyword, "pattern", pattern,
                "personType", personType, "department", department);
        long count = jdbc.sql("SELECT COUNT(*) " + FROM + condition).params(params).query(Long.class).single();
        List<User> rows = jdbc.sql(COLUMNS + FROM + condition + " ORDER BY a.id DESC LIMIT :size OFFSET :offset")
                .params(params).param("size", size).param("offset", ((long) page - 1) * size)
                .query((rs, i) -> project(rs, false)).list();
        return new PageResult<>(rows, count, page, size);
    }

    /** Return one account; fullPhone is used only by the administrator edit view. */
    public Optional<User> one(long id, boolean fullPhone) {
        return jdbc.sql(COLUMNS + FROM + " WHERE a.id=:id").param("id", id)
                .query((rs, i) -> project(rs, fullPhone)).optional();
    }

    /** Map the common projection and mask telephone numbers in lists. */
    private User project(java.sql.ResultSet rs, boolean fullPhone) throws java.sql.SQLException {
        String phone = rs.getString("phone");
        if (!fullPhone && phone != null) {
            phone = phone.length() < 5 ? "****" : "****" + phone.substring(phone.length() - 4);
        }
        return new User(rs.getString("id"), rs.getString("employee_no"), rs.getString("username"),
                rs.getString("display_name"), phone, rs.getString("department"), rs.getString("building"),
                rs.getString("status"), rs.getString("role_code"), rs.getInt("version"),
                rs.getBoolean("must_change_password"), rs.getString("person_type"),
                rs.getObject("start_year", Integer.class), rs.getString("issued_org_code"),
                rs.getTimestamp("last_login_at") == null ? null : rs.getTimestamp("last_login_at").toInstant(),
                rs.getString("current_org_code"), rs.getString("building_code"));
    }

    /** Get approved organization options. */
    public List<Organization> organizations() {
        return jdbc.sql("""
                SELECT org_code,college_id,college_name,department_name,person_type FROM user_numbering_org
                WHERE active=TRUE ORDER BY college_name,department_name,org_code
                """).query(Organization.class).list();
    }

    /** Look up an opaque school-issued organization code. */
    public Optional<Organization> organization(String code) {
        return jdbc.sql("""
                SELECT org_code,college_id,college_name,department_name,person_type FROM user_numbering_org
                WHERE active=TRUE AND org_code=:code
                """).param("code", code).query(Organization.class).optional();
    }

    /** Read enabled leaves only; grouping nodes are not selectable keys. */
    public List<BuildingOption> buildingOptions() {
        return jdbc.sql("""
                SELECT building_code,campus_name,zone_name,building_name FROM user_building_option
                WHERE active=TRUE ORDER BY campus_name,zone_name,building_name,building_code
                """).query(BuildingOption.class).list();
    }

    /** Resolve an enabled building leaf by its stable catalog code. */
    public Optional<BuildingOption> building(String code) {
        return jdbc.sql("""
                SELECT building_code,campus_name,zone_name,building_name FROM user_building_option
                WHERE active=TRUE AND building_code=:code
                """).param("code", code).query(BuildingOption.class).optional();
    }

    /** Initialize and lock the counter for exactly one college. */
    public int lockCounter(String college) {
        boolean exists = jdbc.sql("SELECT COUNT(*) FROM college_number_sequence WHERE college_id=:id")
                .param("id", college).query(Long.class).single() != 0;
        if (!exists) {
            int high = jdbc.sql("""
                    SELECT p.employee_no FROM user_profile p
                    JOIN user_numbering_org o ON o.org_code=SUBSTRING(p.employee_no,8,4)
                    WHERE o.college_id=:id
                    """).param("id", college).query(String.class).list().stream()
                    .filter(number -> number.matches("[SE]-[0-9]{4}-[0-9]{4}-[0-9]{5}"))
                    .mapToInt(number -> Integer.parseInt(number.substring(12))).max().orElse(0);
            try {
                jdbc.sql("INSERT INTO college_number_sequence(college_id,last_serial) VALUES (:id,:high)")
                        .param("id", college).param("high", high).update();
            } catch (DuplicateKeyException ignored) {
                // A concurrent transaction initialized the same row.
            }
        }
        return jdbc.sql("SELECT last_serial FROM college_number_sequence WHERE college_id=:id FOR UPDATE")
                .param("id", college).query(Integer.class).single();
    }

    /** Persist the last issued number inside the account transaction. */
    public void saveCounter(String college, int serial) {
        jdbc.sql("UPDATE college_number_sequence SET last_serial=:serial WHERE college_id=:id")
                .param("id", college).param("serial", serial).update();
    }

    /** Check whether a protected bootstrap or legacy number is already occupied. */
    public boolean numberExists(String number) {
        return jdbc.sql("SELECT COUNT(*) FROM user_profile WHERE employee_no=:number")
                .param("number", number).query(Long.class).single() != 0;
    }

    /** Record immutable issuance metadata and the optional stable source key. */
    public void saveIssuance(long id, Organization org, String type, int year, String source) {
        jdbc.sql("""
                UPDATE user_profile SET person_type=:type,start_year=:year,issued_org_code=:org,
                issued_college_id=:college,source_person_key=:source WHERE user_id=:id
                """).param("type", type).param("year", year).param("org", org.orgCode())
                .param("college", org.collegeId()).param("source", source).param("id", id).update();
    }

    /** Lock the guard row before changes which affect administrator availability. */
    public void lockAdminRole() {
        jdbc.sql("SELECT id FROM `role` WHERE code='ADMIN' FOR UPDATE").query(Short.class).single();
    }

    /** Count currently enabled administrators. */
    public long countEnabledAdmins() {
        return jdbc.sql("""
                SELECT COUNT(*) FROM user_account a JOIN user_role ur ON ur.user_id=a.id
                JOIN `role` r ON r.id=ur.role_id WHERE a.status='ACTIVE' AND r.code='ADMIN'
                """).query(Long.class).single();
    }

    /** Remove existing role associations only while applying a confirmed replacement. */
    public void clearRoles(long id) {
        jdbc.sql("DELETE FROM user_role WHERE user_id=:id").param("id", id).update();
    }

    /** Persist editable profile values including intentional nulls. */
    public void updateProfile(long id, String name, String phone, String department, String building,
                              String currentOrgCode, String buildingCode) {
        jdbc.sql("""
                UPDATE user_profile SET display_name=:name,phone=:phone,department=:department,building=:building,
                current_org_code=:currentOrgCode,building_code=:buildingCode
                WHERE user_id=:id
                """).param("id", id).param("name", name).param("phone", phone)
                .param("department", department).param("building", building)
                .param("currentOrgCode", currentOrgCode).param("buildingCode", buildingCode).update();
    }

    /** Append a sanitized audit record in the surrounding transaction. */
    public void audit(Actor actor, String action, long id, String before, String after) {
        jdbc.sql("""
                INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,before_data,after_data,
                client_ip,user_agent,trace_id) VALUES (:actor,:action,'USER',:id,'SUCCESS',:before,:after,:ip,:ua,:trace)
                """).param("actor", actor.userId()).param("action", action).param("id", id)
                .param("before", before).param("after", after).param("ip", actor.ip())
                .param("ua", actor.userAgent()).param("trace", actor.traceId()).update();
    }

    /** Consult live role and status, not event delivery, for dispatcher eligibility. */
    public List<Long> eligibleWorkers() {
        return jdbc.sql("""
                SELECT a.id FROM user_account a JOIN user_role ur ON ur.user_id=a.id
                JOIN `role` r ON r.id=ur.role_id WHERE a.status='ACTIVE' AND r.code='WORKER' ORDER BY a.id
                """).query(Long.class).list();
    }
}
