package com.aiceo.ism.market;

public final class VolumeSignalCalculator {
    private static final long EXCELLENT_VOLUME = 1_000_000L;
    private static final long GOOD_VOLUME = 500_000L;
    private static final long ACCEPTABLE_VOLUME = 150_000L;
    private static final long WEAK_VOLUME = 75_000L;

    private VolumeSignalCalculator() {
    }

    public static int liquidityScore(IntradaySnapshot snapshot) {
        int score = 4;
        if (snapshot.volume() >= EXCELLENT_VOLUME) {
            score += 3;
        } else if (snapshot.volume() >= GOOD_VOLUME) {
            score += 2;
        } else if (snapshot.volume() >= ACCEPTABLE_VOLUME) {
            score += 1;
        } else if (snapshot.volume() < WEAK_VOLUME) {
            score -= 2;
        }

        if (snapshot.relativeVolume() >= 2.0) {
            score += 2;
        } else if (snapshot.relativeVolume() >= 1.2) {
            score += 1;
        } else if (snapshot.relativeVolume() < 0.7) {
            score -= 1;
        }

        if (snapshot.currentPrice() < 20) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    public static int shockScore(double relativeVolume, double absolutePriceMovePercent, double intradayRangePercent) {
        int score = 4;
        if (relativeVolume >= 3.0) {
            score += 4;
        } else if (relativeVolume >= 2.0) {
            score += 3;
        } else if (relativeVolume >= 1.5) {
            score += 2;
        } else if (relativeVolume >= 1.2) {
            score += 1;
        }

        if (absolutePriceMovePercent >= 2.0) {
            score += 1;
        }
        if (intradayRangePercent >= 2.5) {
            score += 1;
        }
        if (intradayRangePercent > 5.0) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    public static int combinedScore(IntradaySnapshot snapshot, double priceMovePercent, double intradayRangePercent) {
        int liquidityScore = liquidityScore(snapshot);
        int shockScore = shockScore(snapshot.relativeVolume(), Math.abs(priceMovePercent), intradayRangePercent);
        int score = Math.round((liquidityScore * 0.6f) + (shockScore * 0.4f));
        if (liquidityScore <= 3) {
            score = Math.min(score, 4);
        }
        if (snapshot.relativeVolume() < 0.7) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    public static String signal(int score, int liquidityScore, int shockScore, double relativeVolume) {
        if (liquidityScore <= 2 || score <= 3) {
            return "Reject";
        }
        if (liquidityScore <= 4) {
            return "Weak Liquidity";
        }
        if (score >= 9 && shockScore >= 8 && relativeVolume >= 2.0) {
            return "High Participation";
        }
        if (score >= 7) {
            return "Tradable Volume";
        }
        if (shockScore <= 5) {
            return "Normal Volume";
        }
        return "Acceptable Liquidity";
    }
}
