package edu.campus.repair.service;

import edu.campus.repair.common.dto.UserAdminModels.Actor;
import edu.campus.repair.common.dto.UserAdminModels.Edit;
import edu.campus.repair.common.dto.UserAdminModels.EligibilityChanged;
import edu.campus.repair.common.dto.UserAdminModels.Organization;
import edu.campus.repair.common.dto.UserAdminModels.BuildingOption;
import edu.campus.repair.common.dto.UserAdminModels.Reset;
import edu.campus.repair.common.dto.UserAdminModels.User;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.entity.AccountStatus;
import edu.campus.repair.entity.RoleCode;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.entity.UserProfile;
import edu.campus.repair.mapper.RoleMapper;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.mapper.UserAdminRepository;
import edu.campus.repair.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Year;
import java.util.List;

/** Account administration with version checks, durable audit and server-issued identifiers. */
@Service
@RequiredArgsConstructor
public class UserAdminService {
    private final UserAccountMapper accounts;
    private final UserProfileMapper profiles;
    private final RoleMapper roles;
    private final UserAdminRepository repo;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final UserNumberService numbers;
    private final ApplicationEventPublisher events;

    /** Return a filtered page and reject invalid filters rather than silently broadening it. */
    public PageResult<User> list(String role, String status, String keyword,
                                 String personType, String department, int page, int size) {
        String r = optional(role, 16);
        String s = optional(status, 16);
        String q = optional(keyword, 64);
        String type = optional(personType, 12);
        String dept = optional(department, 128);
        if (type != null && !"STUDENT".equals(type) && !"STAFF".equals(type)) {
            throw invalid("INVALID_PERSON_TYPE", "Unknown person type");
        }
        if (r != null) {
            role(r);
        }
        if (s != null) {
            status(s);
        }
        if (page < 1 || size < 1 || size > 100) {
            throw invalid("INVALID_PAGE", "Page or page size is invalid");
        }
        return repo.list(r == null ? "" : r, s == null ? "" : s, q == null ? "" : q,
                type == null ? "" : type, dept == null ? "" : dept, page, size);
    }

    /** Load a profile (including the phone, for authorized editing). */
    public User detail(long id) {
        return repo.one(id, true).orElseThrow(this::missing);
    }

    /** Expose the configured and enabled organization dictionary. */
    public List<Organization> organizations() {
        return repo.organizations();
    }

    public List<BuildingOption> buildingOptions() {
        return repo.buildingOptions();
    }

    /** Lookup the current effective set of worker IDs. */
    public List<Long> eligibleWorkers() {
        return repo.eligibleWorkers();
    }

    /** Create an account and append audit in the same transaction. */
    @Transactional
    public User create(Edit edit, Actor actor) {
        return createInternal(edit, actor, false);
    }

    /** Create a CSV row in the importing transaction, with no privilege elevation. */
    @Transactional
    public User createImported(Edit edit, Actor actor) {
        return createInternal(edit, actor, true);
    }

    /** Local-only runner registers synthetic operations in its own ledger, not the user audit log. */
    @Transactional
    public User createForLocalSeed(Edit edit) {
        if (edit.sourcePersonKey() == null || !edit.sourcePersonKey().startsWith("local-dev-v3:account:")
                || "ADMIN".equals(edit.role())) {
            throw new IllegalArgumentException("Invalid local demo account");
        }
        return createInternal(edit, null, false);
    }

    /** Apply shared validation, allocate a number and save the aggregate. */
    private User createInternal(Edit edit, Actor actor, boolean imported) {
        if (edit.employeeNo() != null || edit.initialPassword() != null || edit.version() != null) {
            throw invalid("SERVER_ASSIGNED", "The login number and initial password are assigned by the system");
        }
        String username = required(edit.username(), 64);
        String displayName = required(edit.displayName(), 64);
        String phone = optional(edit.phone(), 32);
        String building = imported ? optional(edit.building(), 64) : null;
        if (!imported && (optional(edit.building(), 64) != null || edit.currentOrgCode() != null)) {
            throw invalid("CATALOG_REQUIRED", "Select the organization and building from the directory");
        }
        BuildingOption buildingOption = buildingOption(edit);
        String source = optional(edit.sourcePersonKey(), 128);
        String type = required(edit.personType(), 12);
        int year = edit.startYear() == null ? 0 : edit.startYear();
        if (year < 1000 || year > Year.now(clock).getValue()) {
            throw invalid("INVALID_START_YEAR", "Enter a valid admission or employment year");
        }
        RoleCode role = role(edit.role() == null && imported ? "REPORTER" : edit.role());
        if (!List.of("STUDENT", "STAFF").contains(type)
                || ("STUDENT".equals(type) && role != RoleCode.REPORTER)
                || (imported && role == RoleCode.ADMIN)) {
            throw invalid("INVALID_PERSON_TYPE", "The person type and role do not match");
        }
        String code = required(edit.orgCode(), 4);
        if (!code.matches("[0-9]{4}")) {
            throw invalid("INVALID_ORG_CODE", "Use the school-issued four-digit organization code");
        }
        Organization org = repo.organization(code)
                .orElseThrow(() -> invalid("INVALID_ORG_CODE", "The organization code is not enabled"));
        if (!imported) {
            requireAffiliation(org, type);
        }
        if (buildingOption != null) {
            building = buildingOption.buildingName();
        }
        AccountStatus status = edit.status() == null ? AccountStatus.ACTIVE : status(edit.status());
        if (role == RoleCode.ADMIN) {
            repo.lockAdminRole();
        }
        String number = numbers.issue(org, year);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setStatus(status);
        account.setPasswordHash(encoder.encode(number));
        account.setMustChangePassword(true);
        accounts.insert(account);
        UserProfile profile = new UserProfile();
        profile.setUserId(account.getId());
        profile.setDisplayName(displayName);
        profile.setPhone(phone);
        profile.setBuilding(building);
        profile.setDepartment(org.departmentName());
        profile.setEmployeeNo(number);
        profiles.insert(profile);
        try {
            repo.saveIssuance(account.getId(), org, type, year, source);
            if (!imported) {
                repo.updateProfile(account.getId(), displayName, phone, org.departmentName(), building,
                        org.orgCode(), buildingOption == null ? null : buildingOption.buildingCode());
            }
        } catch (DuplicateKeyException duplicate) {
            throw invalid("DUPLICATE_SOURCE_PERSON", "The roster reference already exists");
        }
        accounts.insertUserRole(account.getId(), roles.selectByCode(role).getId());
        if (actor != null) {
            repo.audit(actor, imported ? "USER_IMPORT_CREATE" : "USER_CREATE", account.getId(),
                    null, snapshot(status.name(), role.name()));
        }
        return detail(account.getId());
    }

    /** Edit mutable profile fields and optionally change role without changing the login number. */
    @Transactional
    public User edit(long id, Edit edit, Actor actor) {
        if (edit.employeeNo() != null || edit.initialPassword() != null || edit.status() != null
                || edit.personType() != null || edit.startYear() != null || edit.orgCode() != null
                || edit.sourcePersonKey() != null) {
            throw invalid("READ_ONLY_FIELD", "Use the dedicated action; issued identity fields cannot be edited");
        }
        repo.lockAdminRole();
        User before = detail(id);
        UserAccount account = versioned(id, edit.version());
        RoleCode newRole = role(edit.role());
        if ("STUDENT".equals(before.personType()) && newRole != RoleCode.REPORTER) {
            throw invalid("INVALID_ROLE", "A student must have the reporter role");
        }
        boolean roleChanged = !newRole.name().equals(before.role());
        if (roleChanged && newRole != RoleCode.ADMIN) {
            protectAdmin(before, id, actor);
        }
        String department = before.department();
        String currentOrgCode = before.currentOrgCode();
        if (edit.currentOrgCode() != null) {
            var org = repo.organization(required(edit.currentOrgCode(), 4))
                    .orElseThrow(() -> invalid("INVALID_ORG_CODE", "The organization code is not enabled"));
            requireAffiliation(org, before.personType());
            department = org.departmentName();
            currentOrgCode = org.orgCode();
        } else if (edit.department() != null && !java.util.Objects.equals(optional(edit.department(), 128), department)) {
            throw invalid("CATALOG_REQUIRED", "Select the organization from the directory");
        }
        String building = before.building();
        String buildingCode = before.buildingCode();
        BuildingOption chosen = buildingOption(edit);
        if (chosen != null || Boolean.TRUE.equals(edit.clearBuilding())) {
            building = chosen == null ? null : chosen.buildingName();
            buildingCode = chosen == null ? null : chosen.buildingCode();
        } else if (edit.building() != null && !java.util.Objects.equals(optional(edit.building(), 64), building)) {
            throw invalid("CATALOG_REQUIRED", "Select the building from the directory");
        }
        account.setUsername(required(edit.username(), 64));
        if (roleChanged) {
            account.setTokenVersion(account.getTokenVersion() + 1);
        }
        saveVersion(account);
        repo.updateProfile(id, required(edit.displayName(), 64), optional(edit.phone(), 32),
                department, building, currentOrgCode, buildingCode);
        if (roleChanged) {
            repo.clearRoles(id);
            accounts.insertUserRole(id, roles.selectByCode(newRole).getId());
            events.publishEvent(new EligibilityChanged(id));
        }
        repo.audit(actor, roleChanged ? "USER_ROLE_CHANGE" : "USER_UPDATE", id,
                snapshot(before.status(), before.role()), snapshot(before.status(), newRole.name()));
        return detail(id);
    }

    private void requireAffiliation(Organization organization, String personType) {
        if (personType == null || !personType.equals(organization.personType())) {
            throw invalid("ORG_TYPE_MISMATCH", "The organization is not configured for this person type");
        }
    }

    private BuildingOption buildingOption(Edit edit) {
        if (edit.buildingCode() == null) {
            return null;
        }
        if (Boolean.TRUE.equals(edit.clearBuilding())) {
            throw invalid("INVALID_BUILDING", "Choose one building or clear it, not both");
        }
        return repo.building(required(edit.buildingCode(), 64))
                .orElseThrow(() -> invalid("INVALID_BUILDING", "Select an enabled building"));
    }

    /** Toggle login access; removing an enabled worker is visible immediately to candidate reads. */
    @Transactional
    public void changeStatus(long id, String raw, Integer version, Actor actor) {
        AccountStatus target = status(raw);
        repo.lockAdminRole();
        User before = detail(id);
        UserAccount account = versioned(id, version);
        if (account.getStatus() == target) {
            return;
        }
        if (target == AccountStatus.DISABLED) {
            protectAdmin(before, id, actor);
            account.disable();
        } else {
            account.enable();
        }
        saveVersion(account);
        repo.audit(actor, "USER_STATUS_CHANGE", id, snapshot(before.status(), before.role()),
                snapshot(target.name(), before.role()));
        events.publishEvent(new EligibilityChanged(id));
    }

    /** Restore this account's initial password, revoke old sessions and require a password change. */
    @Transactional
    public Reset reset(long id, Integer version, Actor actor) {
        User before = detail(id);
        UserAccount account = versioned(id, version);
        account.resetPassword(encoder.encode(before.employeeNo()));
        account.setFailedLoginCount(0);
        account.setLockedUntil(null);
        saveVersion(account);
        repo.audit(actor, "USER_PASSWORD_RESET", id, null, "{\"mustChangePassword\":true}");
        return new Reset(version + 1, true);
    }

    /** Ensure at least one active administrator remains and prevent self-disable or demotion. */
    private void protectAdmin(User before, long id, Actor actor) {
        if ("ADMIN".equals(before.role())
                && (actor.userId() == id || ("ACTIVE".equals(before.status()) && repo.countEnabledAdmins() <= 1))) {
            throw invalid("ADMIN_PROTECTED", "You cannot disable or demote this administrator");
        }
    }

    /** Validate a write against the optimistic version supplied by the caller. */
    private UserAccount versioned(long id, Integer version) {
        if (version == null || version < 0 || version == Integer.MAX_VALUE) {
            throw invalid("INVALID_VERSION", "A valid account version is required");
        }
        UserAccount account = accounts.selectById(id);
        if (account == null) {
            throw missing();
        }
        if (!version.equals(account.getVersion())) {
            throw conflict();
        }
        return account;
    }

    /** Commit one optimistic update or reject the conflicting write. */
    private void saveVersion(UserAccount account) {
        if (accounts.updateById(account) != 1) {
            throw conflict();
        }
    }

    /** Convert a closed role enumeration to a typed value. */
    private RoleCode role(String raw) {
        try {
            return RoleCode.valueOf(required(raw, 16));
        } catch (IllegalArgumentException ex) {
            throw invalid("INVALID_ROLE", "Invalid role");
        }
    }

    /** Convert an enabled-state value. */
    private AccountStatus status(String raw) {
        try {
            return AccountStatus.valueOf(required(raw, 16));
        } catch (IllegalArgumentException ex) {
            throw invalid("INVALID_STATUS", "Invalid status");
        }
    }

    /** Normalize a bounded optional field. */
    private String optional(String raw, int max) {
        String value = raw == null ? "" : raw.strip();
        if (value.codePointCount(0, value.length()) > max) {
            throw invalid("FIELD_TOO_LONG", "A field exceeds its maximum length");
        }
        return value.isEmpty() ? null : value;
    }

    /** Normalize a required field. */
    private String required(String raw, int max) {
        String value = optional(raw, max);
        if (value == null) {
            throw invalid("REQUIRED_FIELD", "A required field is missing");
        }
        return value;
    }

    /** Keep only whitelisted, enumerated information in audit snapshots. */
    private String snapshot(String status, String role) {
        return "{\"status\":\"" + status + "\",\"role\":\"" + role + "\"}";
    }

    /** Map administrator-input failures to the repository HTTP contract. */
    private BizException invalid(String reason, String message) {
        return new BizException(BizCode.VALIDATION, reason, message);
    }

    /** Account not found. */
    private BizException missing() {
        return new BizException(BizCode.NOT_FOUND, "USER_NOT_FOUND", "Account not found");
    }

    /** Concurrent update. */
    private BizException conflict() {
        return new BizException(BizCode.CONFLICT, "CONCURRENT_UPDATE", "Account changed; refresh and retry");
    }
}
