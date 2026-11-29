package com.quoter.card;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.quoter.fonts.BundledFonts.Family;
import com.quoter.fonts.BundledFonts.Style;

/**
 * A named visual style. Presets only reference bundled fonts and literal
 * colours, which is what makes the same preset render identically on any
 * machine.
 */
public record CardPreset(String id, String name, String background, String ink, String accent,
                         Family quoteFamily, Style quoteStyle, Family metaFamily, Style metaStyle,
                         boolean framed) {

    public CardPreset {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
    }

    public static final List<CardPreset> ALL = List.of(
            new CardPreset("paper", "Paper & Ink", "#F4F1EA", "#1A1A1A", "#9E2A2B",
                    Family.PLEX_SERIF, Style.REGULAR, Family.PLEX_SERIF, Style.ITALIC, false),
            new CardPreset("broadsheet", "Broadsheet", "#FFFFFF", "#111111", "#111111",
                    Family.OLD_STANDARD, Style.REGULAR, Family.OLD_STANDARD, Style.ITALIC, true),
            new CardPreset("midnight", "Midnight", "#15171C", "#F4F1EA", "#C9A227",
                    Family.PLEX_SERIF, Style.ITALIC, Family.PLEX_SERIF, Style.REGULAR, false),
            new CardPreset("typewriter", "Typewriter", "#EDE6D6", "#2B2B2B", "#7A6F5A",
                    Family.COURIER_PRIME, Style.REGULAR, Family.COURIER_PRIME, Style.ITALIC, false),
            new CardPreset("modern", "Modern", "#1F3A5F", "#FFFFFF", "#F2C14E",
                    Family.LATO, Style.BOLD, Family.LATO, Style.REGULAR, false));

    public static CardPreset defaultPreset() {
        return ALL.getFirst();
    }

    public static Optional<CardPreset> byId(String id) {
        return ALL.stream().filter(preset -> preset.id().equals(id)).findFirst();
    }

    @Override
    public String toString() {
        return name;
    }
}
