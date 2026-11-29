package com.quoter.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import com.quoter.dao.QuoteDao;
import com.quoter.model.Quote;

/**
 * A small set of public-domain quotes the user can load on purpose from the
 * empty state. Nothing is ever seeded silently.
 */
public final class StarterQuotes {

    private static final String RESOURCE = "/starter_quotes.tsv";

    private StarterQuotes() {
    }

    /** Parses the bundled TSV: book, quote, author, category. */
    public static List<Quote> load() {
        try (InputStream stream = StarterQuotes.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing resource " + RESOURCE);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            List<Quote> quotes = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\t");
                if (parts.length != 4) {
                    throw new IllegalStateException("Bad starter quote line: " + line);
                }
                quotes.add(new Quote(parts[0].trim(), parts[1].trim(), parts[2].trim(), parts[3].trim()));
            }
            return quotes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Adds starter quotes that are not already in the library; returns how many were added. */
    public static int addMissing(QuoteDao dao) {
        Set<String> existing = dao.getAll().stream()
                .map(quote -> normalise(quote.quote()))
                .collect(Collectors.toSet());
        List<Quote> missing = load().stream()
                .filter(quote -> !existing.contains(normalise(quote.quote())))
                .toList();
        return missing.isEmpty() ? 0 : dao.insertAll(missing);
    }

    private static String normalise(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }
}
