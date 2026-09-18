package com.aiceo.ism.marketmovers;

import java.time.OffsetDateTime;

public record PersistentMoverItem(
        String symbol,
        String companyName,
        String category,
        int currentRank,
        OffsetDateTime firstSeenAt,
        OffsetDateTime latestObservedAt,
        double firstPrice,
        double currentPrice,
        double movePercent,
        Double latestDayChangePercent,
        Long latestVolume,
        int observations,
        int possibleObservations,
        double presenceRate,
        double directionRate,
        double slopePercentPerObservation,
        double recentMovePercent,
        double maxCounterMovePercent,
        double consistencyScore,
        String status,
        boolean qualified
) {
}
