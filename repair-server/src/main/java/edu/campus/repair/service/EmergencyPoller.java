package edu.campus.repair.service;

import edu.campus.repair.common.dto.EmergencyModels.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Independent consumer of committed registrations and overdue timers. */
@Service
@Profile("emergency-simulation & test")
@RequiredArgsConstructor
@Slf4j
public class EmergencyPoller {
    private final EmergencyService service;

    /** No request-thread routing; a failed transaction leaves the item eligible on the next poll. */
    @Scheduled(fixedDelayString = "${emergency.poll-ms:1000}", initialDelayString = "${emergency.initial-ms:1000}")
    public void poll() {
        for (long id : service.pending()) {
            try {
                Result result;
                try {
                    result = service.simulate(id);
                } catch (RuntimeException failure) {
                    result = null;
                }
                service.consume(id, result);
            } catch (RuntimeException failure) {
                log.error("Emergency transaction failed for case {} ({})", id, failure.getClass().getSimpleName());
            }
        }
    }
}
