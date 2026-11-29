package com.quoter.card;

import java.util.Objects;

import com.quoter.model.Quote;

/**
 * Everything needed to render one card. Cards carry only the quote and its
 * attribution: reflections are private and never leave the app on a card.
 */
public record CardSpec(String text, String attribution, CardPreset preset, CardLayout layout, CardSize size) {

    public CardSpec {
        Objects.requireNonNull(text, "text");
        attribution = attribution == null ? "" : attribution;
        Objects.requireNonNull(preset, "preset");
        Objects.requireNonNull(layout, "layout");
        Objects.requireNonNull(size, "size");
    }

    public static CardSpec of(Quote quote, CardPreset preset, CardLayout layout, CardSize size) {
        return new CardSpec(quote.quote().strip(), quote.attribution(), preset, layout, size);
    }
}
