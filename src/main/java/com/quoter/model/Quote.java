package com.quoter.model;

import java.time.Instant;
import java.util.Objects;

/**
 * An immutable quote. {@code createdAt} is {@code null} for quotes that have
 * not been stored yet.
 */
public record Quote(int id, String book, String quote, String author, String category, Instant createdAt) {

    public static final String UNKNOWN_BOOK = "Unknown Book";
    public static final String UNKNOWN_AUTHOR = "Unknown Author";
    public static final String DEFAULT_CATEGORY = "General";

    public Quote {
        book = Objects.requireNonNull(book, "book");
        quote = Objects.requireNonNull(quote, "quote");
        author = Objects.requireNonNull(author, "author");
        category = Objects.requireNonNull(category, "category");
    }

    public Quote(int id, String book, String quote, String author, String category) {
        this(id, book, quote, author, category, null);
    }

    public Quote(String book, String quote, String author, String category) {
        this(0, book, quote, author, category, null);
    }

    public boolean hasKnownAuthor() {
        return !author.isBlank() && !UNKNOWN_AUTHOR.equals(author);
    }

    public boolean hasKnownBook() {
        return !book.isBlank() && !UNKNOWN_BOOK.equals(book);
    }

    /** "Author, Book" leaving out unknown parts; empty when neither is known. */
    public String attribution() {
        if (hasKnownAuthor() && hasKnownBook()) {
            return author + ", " + book;
        }
        if (hasKnownAuthor()) {
            return author;
        }
        return hasKnownBook() ? book : "";
    }
}
