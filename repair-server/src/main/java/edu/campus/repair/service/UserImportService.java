package edu.campus.repair.service;

import edu.campus.repair.common.dto.UserAdminModels.Actor;
import edu.campus.repair.common.dto.UserAdminModels.Edit;
import edu.campus.repair.common.dto.UserAdminModels.Job;
import edu.campus.repair.common.dto.UserAdminModels.Row;
import edu.campus.repair.common.dto.UserAdminModels.User;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.UserImportRepository;
import edu.campus.repair.mapper.UserImportRepository.Work;
import edu.campus.repair.util.UserCsv;
import edu.campus.repair.util.UserImportCipher;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Accepts whole files and processes durable, resumable rows in bounded slices. */
@Service
@RequiredArgsConstructor
public class UserImportService {
    private static final Logger LOG = LoggerFactory.getLogger(UserImportService.class);
    private static final int SLICE = 32;
    private final UserImportRepository jobs;
    private final UserAdminService accounts;
    private final UserImportCipher cipher;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** Validate structure and enqueue exactly once per administrator retry key/file combination. */
    public Job submit(byte[] bytes, String key, Actor actor) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{12,64}")) {
            throw invalid("INVALID_IDEMPOTENCY_KEY", "A valid import retry key is required");
        }
        String hash = cipher.fingerprint(bytes);
        var registered = jobs.findKey(actor.userId(), key);
        if (registered.isPresent()) {
            return duplicate(registered.get(), hash);
        }
        int total = UserCsv.parse(bytes).size();
        String id = UUID.randomUUID().toString();
        try {
            jobs.enqueue(id, actor, key, hash, cipher.seal(bytes, id), total);
        } catch (DuplicateKeyException race) {
            return duplicate(jobs.findKey(actor.userId(), key).orElseThrow(() -> race), hash);
        }
        return state(id, actor.userId());
    }

    /** Retrieve one task without permitting other admins to read its contents. */
    public Job state(String id, long actor) {
        return jobs.find(id, actor).orElseThrow(
                () -> new BizException(BizCode.NOT_FOUND, "IMPORT_NOT_FOUND", "Import task not found"));
    }

    /** Return the caller's task history. */
    public PageResult<Job> list(long actor, int page, int size) {
        page(page, size);
        return jobs.list(actor, page, size);
    }

    /** Return a paged result without contact fields or credentials. */
    public PageResult<Row> rows(String id, long actor, boolean errors, int page, int size) {
        page(page, size);
        state(id, actor);
        return jobs.rows(id, errors, page, size);
    }

    /** Take the next job slice; commit each valid account and its outcome together. */
    @Scheduled(fixedDelayString = "${app.users.import-poll-ms:1000}")
    public void tick() {
        jobs.next().ifPresent(this::process);
    }

    /** Remove expired report metadata and any orphaned results through the foreign key. */
    @Scheduled(fixedDelayString = "${app.users.import-cleanup-ms:3600000}")
    public void cleanup() {
        jobs.expire(clock.instant().minus(Duration.ofDays(30)));
    }

    /** Complete the next slice; after a process restart the cursor resumes from committed rows. */
    private void process(Work work) {
        String id = work.job().id();
        try {
            if (work.payload() == null) {
                return;
            }
            List<UserCsv.Record> rows = UserCsv.parse(cipher.open(work.payload(), id));
            for (int i = work.job().processed(); i < Math.min(rows.size(), work.job().processed() + SLICE); i++) {
                processOne(id, i, rows.get(i), work.actor());
            }
        } catch (RuntimeException ex) {
            LOG.warn("Import {} interrupted; traceId={}; type={}", id, work.job().traceId(),
                    ex.getClass().getSimpleName());
            jobs.stop(id);
        }
    }

    /** Lock the resume cursor and process one record; on failure roll back the entire account row. */
    private void processOne(String id, int index, UserCsv.Record row, Actor actor) {
        try {
            tx.executeWithoutResult(status -> {
                Job job = jobs.lock(id);
                if (openAt(job, index)) {
                    User user = accounts.createImported(toEdit(row.fields()), actor);
                    jobs.record(job, row.line(), Long.valueOf(user.id()), user.employeeNo(), null);
                }
            });
        } catch (BizException validation) {
            if (validation.code() != BizCode.VALIDATION) {
                throw validation;
            }
            tx.executeWithoutResult(status -> {
                Job job = jobs.lock(id);
                if (openAt(job, index)) {
                    jobs.record(job, row.line(), null, null, validation.reason());
                }
            });
        }
    }

    /** True only for the next unprocessed row of an unfinished task. */
    private boolean openAt(Job job, int index) {
        return ("QUEUED".equals(job.status()) || "RUNNING".equals(job.status())) && job.processed() == index;
    }

    /** Map the versioned CSV columns without accepting supplied login identifiers. */
    private Edit toEdit(List<String> fields) {
        if (fields.size() != 9) {
            throw invalid("COLUMN_COUNT", "The row does not match the template");
        }
        int year;
        try {
            year = Integer.parseInt(fields.get(3).strip());
        } catch (NumberFormatException ex) {
            throw invalid("INVALID_START_YEAR", "Use a four-digit year");
        }
        if (!fields.get(3).strip().matches("[0-9]{4}")) {
            throw invalid("INVALID_START_YEAR", "Use a four-digit year");
        }
        String role = fields.get(7).isBlank() ? "REPORTER" : fields.get(7).strip();
        return new Edit(fields.get(0), fields.get(1), fields.get(5), fields.get(6), role,
                null, null, fields.get(2), year, fields.get(4), fields.get(8), null, null, null);
    }

    /** Accept only the exact same upload for a reused idempotency key. */
    private Job duplicate(Work work, String hash) {
        if (!work.hash().equals(hash)) {
            throw new BizException(BizCode.CONFLICT, "IMPORT_KEY_REUSED", "Use a new key for a different file");
        }
        return work.job();
    }

    /** Reject a malformed pagination request. */
    private void page(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw invalid("INVALID_PAGE", "Page or page size is invalid");
        }
    }

    /** Map a safe validation message. */
    private BizException invalid(String reason, String message) {
        return new BizException(BizCode.VALIDATION, reason, message);
    }
}
