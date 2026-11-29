package com.quoter.model;

import java.util.List;
import java.util.Map;

/** Everything Quoter stores, in one value: what a backup contains. */
public record LibrarySnapshot(List<Quote> quotes, List<ReviewState> reviewStates,
                              List<DailyEntry> dailyLog, Map<String, String> settings) {

    public LibrarySnapshot {
        quotes = List.copyOf(quotes);
        reviewStates = List.copyOf(reviewStates);
        dailyLog = List.copyOf(dailyLog);
        settings = Map.copyOf(settings);
    }
}
