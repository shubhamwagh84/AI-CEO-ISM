package com.aiceo.ism.signals;

public record DailyNewsSimilarEvent(
        String event,
        String stocks,
        String marketReaction,
        String lesson
) {
}
