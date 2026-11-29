package com.quoter.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.quoter.model.DailyEntry;
import com.quoter.model.Quote;

/**
 * Renders the library as Markdown, grouped by category. Unlike cards, this
 * export is for the user, so it includes their reflections.
 */
public final class MarkdownExporter {

    private MarkdownExporter() {
    }

    public static String render(List<Quote> quotes, List<DailyEntry> log, LocalDate exportedOn) {
        Map<Integer, List<DailyEntry>> notes = log.stream()
                .filter(entry -> entry.quoteId() != null && entry.hasReflection())
                .sorted(Comparator.comparing(DailyEntry::day))
                .collect(Collectors.groupingBy(DailyEntry::quoteId));

        Map<String, List<Quote>> byCategory = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Quote quote : quotes) {
            String category = quote.category().isBlank() ? Quote.DEFAULT_CATEGORY : quote.category().strip();
            byCategory.computeIfAbsent(category, key -> new java.util.ArrayList<>()).add(quote);
        }

        StringBuilder out = new StringBuilder();
        out.append("# Quoter\n\n");
        out.append("_Exported ").append(exportedOn).append(" \u00B7 ")
                .append(quotes.size()).append(quotes.size() == 1 ? " quote" : " quotes").append("_\n");

        for (Map.Entry<String, List<Quote>> group : byCategory.entrySet()) {
            out.append("\n## ").append(escape(group.getKey())).append("\n");
            List<Quote> sorted = group.getValue().stream()
                    .sorted(Comparator.comparingInt(Quote::id))
                    .toList();
            for (Quote quote : sorted) {
                out.append('\n');
                for (String line : quote.quote().strip().split("\\R")) {
                    out.append("> ").append(line).append('\n');
                }
                String attribution = attribution(quote);
                if (!attribution.isEmpty()) {
                    out.append(">\n> \u2014 ").append(attribution).append('\n');
                }
                List<DailyEntry> quoteNotes = notes.getOrDefault(quote.id(), List.of());
                if (!quoteNotes.isEmpty()) {
                    out.append('\n');
                    for (DailyEntry note : quoteNotes) {
                        out.append("- **").append(note.day()).append("** ")
                                .append(note.reflection().strip().replaceAll("\\R+", " ")).append('\n');
                    }
                }
            }
        }
        return out.toString();
    }

    private static String attribution(Quote quote) {
        if (quote.hasKnownAuthor() && quote.hasKnownBook()) {
            return quote.author() + ", *" + quote.book() + "*";
        }
        if (quote.hasKnownAuthor()) {
            return quote.author();
        }
        return quote.hasKnownBook() ? "*" + quote.book() + "*" : "";
    }

    private static String escape(String heading) {
        return heading.replace("#", "\\#");
    }
}
