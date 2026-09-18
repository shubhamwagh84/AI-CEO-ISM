package com.aiceo.ism.marketmovers;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class PersistentMoverCalculator {
    static final int MINIMUM_OBSERVATIONS = 4;
    private static final double MINIMUM_MOVE_PERCENT = 0.5;
    private static final double MINIMUM_PRESENCE_RATE = 70.0;
    private static final double MINIMUM_DIRECTION_RATE = 65.0;

    private PersistentMoverCalculator() {
    }

    static List<PersistentMoverItem> calculate(
            MarketMoverCategory category,
            List<MarketMoverObservation> observations,
            List<OffsetDateTime> snapshotTimes
    ) {
        Map<String, List<MarketMoverObservation>> bySymbol = new LinkedHashMap<>();
        for (MarketMoverObservation observation : observations) {
            bySymbol.computeIfAbsent(observation.symbol(), ignored -> new ArrayList<>()).add(observation);
        }

        return bySymbol.values().stream()
                .map(items -> calculateOne(category, items, snapshotTimes))
                .sorted(Comparator.comparing(PersistentMoverItem::qualified).reversed()
                        .thenComparing(PersistentMoverItem::consistencyScore, Comparator.reverseOrder())
                        .thenComparing(PersistentMoverItem::observations, Comparator.reverseOrder())
                        .thenComparing(PersistentMoverItem::currentRank))
                .toList();
    }

    private static PersistentMoverItem calculateOne(
            MarketMoverCategory category,
            List<MarketMoverObservation> source,
            List<OffsetDateTime> snapshotTimes
    ) {
        List<MarketMoverObservation> items = source.stream()
                .sorted(Comparator.comparing(MarketMoverObservation::observedAt))
                .toList();
        MarketMoverObservation first = items.get(0);
        MarketMoverObservation latest = items.get(items.size() - 1);
        boolean gainer = category == MarketMoverCategory.TOP_GAINERS;

        int possibleObservations = (int) snapshotTimes.stream()
                .filter(time -> !time.isBefore(first.observedAt()) && !time.isAfter(latest.observedAt()))
                .count();
        possibleObservations = Math.max(items.size(), possibleObservations);
        double presenceRate = percentage(items.size(), possibleObservations);
        double movePercent = percentChange(first.price(), latest.price());
        double directionRate = directionRate(items, gainer);
        double slope = regressionSlopePercent(items);
        double recentMove = recentMovePercent(items);
        double maxCounterMove = maxCounterMovePercent(items, gainer);
        boolean directionCorrect = gainer ? movePercent > 0 && slope > 0 : movePercent < 0 && slope < 0;
        boolean recentDirectionCorrect = gainer ? recentMove >= 0 : recentMove <= 0;

        double moveStrength = Math.min(100.0, Math.abs(movePercent) / 2.0 * 100.0);
        double slopeStrength = Math.min(100.0, Math.abs(slope) / 0.08 * 100.0);
        double recentStrength = recentDirectionCorrect ? Math.min(100.0, 50.0 + Math.abs(recentMove) * 25.0) : 0.0;
        double score = directionRate * 0.30
                + presenceRate * 0.25
                + moveStrength * 0.20
                + slopeStrength * 0.15
                + recentStrength * 0.10
                - Math.min(20.0, maxCounterMove * 10.0);
        if (!directionCorrect) {
            score = Math.min(score, 49.0);
        }
        score = round(clamp(score, 0.0, 100.0));

        boolean enoughEvidence = items.size() >= MINIMUM_OBSERVATIONS;
        boolean qualified = enoughEvidence
                && presenceRate >= MINIMUM_PRESENCE_RATE
                && directionRate >= MINIMUM_DIRECTION_RATE
                && Math.abs(movePercent) >= MINIMUM_MOVE_PERCENT
                && directionCorrect
                && recentDirectionCorrect
                && score >= 65.0;

        String status;
        if (!enoughEvidence) {
            status = "BUILDING";
        } else if (!directionCorrect || !recentDirectionCorrect || maxCounterMove >= 1.5) {
            status = "REVERSING";
        } else if (qualified && score >= 80.0) {
            status = gainer ? "STRONG_PERSISTENT_GAINER" : "STRONG_PERSISTENT_LOSER";
        } else if (qualified) {
            status = gainer ? "PERSISTENT_GAINER" : "PERSISTENT_LOSER";
        } else {
            status = "UNSTABLE";
        }

        return new PersistentMoverItem(
                latest.symbol(),
                latest.companyName(),
                category.code(),
                latest.rank(),
                first.observedAt(),
                latest.observedAt(),
                round(first.price()),
                round(latest.price()),
                round(movePercent),
                latest.changePercent(),
                latest.volume(),
                items.size(),
                possibleObservations,
                round(presenceRate),
                round(directionRate),
                round(slope),
                round(recentMove),
                round(maxCounterMove),
                score,
                status,
                qualified
        );
    }

    private static double directionRate(List<MarketMoverObservation> items, boolean gainer) {
        if (items.size() < 2) {
            return 0.0;
        }
        double supporting = 0.0;
        for (int index = 1; index < items.size(); index++) {
            double change = items.get(index).price() - items.get(index - 1).price();
            if (Math.abs(change) < 0.000001) {
                supporting += 0.5;
            } else if ((gainer && change > 0) || (!gainer && change < 0)) {
                supporting += 1.0;
            }
        }
        return percentage(supporting, items.size() - 1);
    }

    private static double regressionSlopePercent(List<MarketMoverObservation> items) {
        if (items.size() < 2) {
            return 0.0;
        }
        double meanX = (items.size() - 1) / 2.0;
        double meanY = items.stream().mapToDouble(MarketMoverObservation::price).average().orElse(0.0);
        if (meanY == 0.0) {
            return 0.0;
        }
        double numerator = 0.0;
        double denominator = 0.0;
        for (int index = 0; index < items.size(); index++) {
            double xDelta = index - meanX;
            numerator += xDelta * (items.get(index).price() - meanY);
            denominator += xDelta * xDelta;
        }
        return denominator == 0.0 ? 0.0 : (numerator / denominator) / meanY * 100.0;
    }

    private static double recentMovePercent(List<MarketMoverObservation> items) {
        int start = Math.max(0, items.size() - 5);
        return percentChange(items.get(start).price(), items.get(items.size() - 1).price());
    }

    private static double maxCounterMovePercent(List<MarketMoverObservation> items, boolean gainer) {
        double extreme = items.get(0).price();
        double maximum = 0.0;
        for (MarketMoverObservation item : items) {
            if (gainer) {
                extreme = Math.max(extreme, item.price());
                maximum = Math.max(maximum, -percentChange(extreme, item.price()));
            } else {
                extreme = Math.min(extreme, item.price());
                maximum = Math.max(maximum, percentChange(extreme, item.price()));
            }
        }
        return maximum;
    }

    private static double percentChange(double from, double to) {
        return from == 0.0 ? 0.0 : ((to - from) / from) * 100.0;
    }

    private static double percentage(double numerator, double denominator) {
        return denominator == 0.0 ? 0.0 : numerator / denominator * 100.0;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
