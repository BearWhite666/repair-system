package edu.campus.repair.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;

/** Deterministic scoring for workers who already passed the eligibility filters. */
public final class DispatchCandidateScorer {
    private static final BigDecimal TWENTY = BigDecimal.valueOf(20);

    private DispatchCandidateScorer() { }

    /** A qualified worker and the signals used to score them. */
    public record Input(long id, String name, boolean buildingMatch, int load, int maxLoad,
                        BigDecimal rating, Instant lastDispatch) { }

    /** Exact ordering value; rounded only when constructing the public response. */
    public record Ranked(Input worker, BigDecimal capacityPoints, BigDecimal ratingPoints, BigDecimal total) { }

    /** Score a qualified worker. Missing historical ratings receive neutral points. */
    public static Ranked score(Input input) {
        BigDecimal capacity = TWENTY.multiply(BigDecimal.valueOf(input.maxLoad() - input.load()))
                .divide(BigDecimal.valueOf(input.maxLoad()), 10, RoundingMode.HALF_UP);
        BigDecimal rating = input.rating() == null ? BigDecimal.valueOf(3) : input.rating();
        BigDecimal ratingPoints = rating.multiply(BigDecimal.valueOf(3));
        BigDecimal total = BigDecimal.valueOf(input.buildingMatch() ? 65 : 40).add(capacity).add(ratingPoints);
        return new Ranked(input, capacity, ratingPoints, total);
    }

    /** Best first, then load, earliest previous dispatch, and a stable ID tie break. */
    public static Comparator<Ranked> order() {
        return Comparator.comparing(Ranked::total).reversed()
                .thenComparingInt(rank -> rank.worker().load())
                .thenComparing(rank -> rank.worker().lastDispatch(), Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparingLong(rank -> rank.worker().id());
    }
}
