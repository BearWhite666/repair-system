package edu.campus.repair.controller;

import edu.campus.repair.common.dto.EmergencyModels.Result;
import edu.campus.repair.common.dto.EmergencyModels.Signal;
import edu.campus.repair.common.dto.EmergencyModels.Simulator;
import java.time.Instant;

/** Test-only clock and controlled responses. No client field selects a decision. */
public class EmergencyFixture implements Simulator {
    Instant instant;
    Result result;
    int calls;

    /** Reset before each transaction scenario. */
    void reset() {
        instant = Instant.now().minusSeconds(120);
        result = new Result("HAZARD", "Possible electrical hazard");
        calls = 0;
    }

    /** Simulate a transport failure for a missing response. */
    @Override
    public Result classify(Signal signal) {
        calls++;
        if (result == null) {
            throw new IllegalStateException("timeout");
        }
        return result;
    }

    /** Test-controlled time. */
    @Override
    public Instant now() {
        return instant;
    }
}
