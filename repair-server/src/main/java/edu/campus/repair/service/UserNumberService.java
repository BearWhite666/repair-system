package edu.campus.repair.service;

import edu.campus.repair.common.dto.UserAdminModels.Organization;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.UserAdminRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** Issues five-digit college-wide numbers inside the account transaction. */
@Service
@RequiredArgsConstructor
public class UserNumberService {
    private final UserAdminRepository repository;

    /** Allocate a new number while holding the college row lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String issue(Organization organization, String type, int year) {
        int sequence = repository.lockCounter(organization.collegeId());
        while (sequence < 99999) {
            String number = String.format(Locale.ROOT, "%s-%04d-%s-%05d",
                    "STUDENT".equals(type) ? "S" : "E", year, organization.orgCode(), ++sequence);
            if (!repository.numberExists(number)) {
                repository.saveCounter(organization.collegeId(), sequence);
                return number;
            }
        }
        throw new BizException(BizCode.VALIDATION, "COLLEGE_SEQUENCE_EXHAUSTED",
                "No five-digit numbers remain for this college");
    }
}
