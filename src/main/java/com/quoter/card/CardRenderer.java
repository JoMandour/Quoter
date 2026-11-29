package com.quoter.card;

import java.io.IOException;
import java.nio.file.Path;

import com.quoter.fonts.BundledFonts;

import javafx.geometry.Rectangle2D;
import javafx.geometry.VPos;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontSmoothingType;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Transform;

/**
 * Composes a card at its exact pixel size with absolute positioning (no CSS,
 * no layout managers) and snapshots it. Every measurement is derived from the
 * card width, so output depends only on the spec and the bundled fonts.
 *
 * <p>Must be called on the JavaFX application thread.
 */
public final class CardRenderer {

    private static final String OPEN_QUOTE = "\u201C";
    private static final String CLOSE_QUOTE = "\u201D";

    private CardRenderer() {
    }

    public static WritableImage render(CardSpec spec, int scale) {
        int s = Math.max(1, scale);
        int width = spec.size().width();
        int height = spec.size().height();
        Pane card = compose(spec);

        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.web(spec.preset().background()));
        parameters.setTransform(Transform.scale(s, s));
        parameters.setViewport(new Rectangle2D(0, 0, width * s, height * s));
        return card.snapshot(parameters, new WritableImage(width * s, height * s));
    }

    public static void exportPng(CardSpec spec, int scale, Path file) throws IOException {
        PngWriter.write(render(spec, scale), file);
    }

    /** Builds the card scene graph at 1&times; (one unit = one output pixel). */
    public static Pane compose(CardSpec spec) {
        CardPreset preset = spec.preset();
        double w = spec.size().width();
        double h = spec.size().height();
        double margin = Math.round(Math.min(w, h) * 0.10);
        double textWidth = w - 2 * margin;
        Color ink = Color.web(preset.ink());
        Color accent = Color.web(preset.accent());

        Pane card = new Pane();
        card.setMinSize(w, h);
        card.setPrefSize(w, h);
        card.setMaxSize(w, h);
        card.setClip(new Rectangle(w, h));
        card.getChildren().add(new Rectangle(w, h, Color.web(preset.background())));

        if (preset.framed()) {
            double inset = Math.round(margin * 0.45);
            Rectangle frame = new Rectangle(inset, inset, w - 2 * inset, h - 2 * inset);
            frame.setFill(Color.TRANSPARENT);
            frame.setStroke(accent);
            frame.setStrokeWidth(Math.max(2, Math.round(w * 0.003)));
            card.getChildren().add(frame);
        }

        TextAlignment alignment = spec.layout() == CardLayout.CENTERED ? TextAlignment.CENTER : TextAlignment.LEFT;

        Text meta = null;
        double metaHeight = 0;
        if (!spec.attribution().isBlank()) {
            meta = text("\u2014 " + spec.attribution(),
                    BundledFonts.font(preset.metaFamily(), preset.metaStyle(), Math.round(w * 0.032)),
                    ink.deriveColor(0, 1, 1, 0.78), textWidth, alignment);
            metaHeight = meta.getLayoutBounds().getHeight();
        }
        double gap = metaHeight > 0 ? Math.round(w * 0.05) : 0;

        // Space reserved above the quote by the layout's ornament.
        double ornament = switch (spec.layout()) {
            case CENTERED -> 0;
            case EDITORIAL -> Math.round(w * 0.06);
            case MARK -> Math.round(w * 0.16);
        };

        String body = spec.layout() == CardLayout.MARK ? spec.text() : OPEN_QUOTE + spec.text() + CLOSE_QUOTE;
        double available = h - 2 * margin - metaHeight - gap - ornament;
        Text quote = fitText(body, preset, w, h, textWidth, available, ink, alignment);
        double quoteHeight = quote.getLayoutBounds().getHeight();

        double blockHeight = ornament + quoteHeight + gap + metaHeight;
        double top = Math.round((h - blockHeight) / 2);

        switch (spec.layout()) {
            case EDITORIAL -> {
                Rectangle rule = new Rectangle(margin, top, Math.round(w * 0.12), Math.max(4, Math.round(w * 0.006)));
                rule.setFill(accent);
                card.getChildren().add(rule);
            }
            case MARK -> {
                double markSize = Math.round(w * 0.30);
                Text mark = text(OPEN_QUOTE, BundledFonts.font(preset.quoteFamily(), BundledFonts.Style.BOLD, markSize),
                        accent, 0, TextAlignment.LEFT);
                mark.setX(margin - Math.round(markSize * 0.04));
                mark.setY(top - Math.round(markSize * 0.18));
                card.getChildren().add(mark);
            }
            case CENTERED -> {
                // No ornament.
            }
        }

        quote.setX(margin);
        quote.setY(top + ornament);
        card.getChildren().add(quote);

        if (meta != null) {
            meta.setX(margin);
            meta.setY(top + ornament + quoteHeight + gap);
            card.getChildren().add(meta);
        }
        return card;
    }

    /**
     * Largest font size (in whole pixels) at which the quote sits comfortably
     * within bookish margins, stepping smaller only when needed to fit long quotes.
     */
    private static Text fitText(String body, CardPreset preset, double cardWidth, double cardHeight,
                                double width, double height, Color ink, TextAlignment alignment) {
        int max = (int) Math.round(cardWidth * 0.056);
        int comfortableMin = (int) Math.round(cardWidth * 0.037);
        int min = (int) Math.round(cardWidth * 0.022);
        double comfortableHeight = Math.min(height, cardHeight * 0.48);

        Text text = text(body, BundledFonts.font(preset.quoteFamily(), preset.quoteStyle(), max), ink, width, alignment);
        for (int size = max; size >= comfortableMin; size--) {
            text.setFont(BundledFonts.font(preset.quoteFamily(), preset.quoteStyle(), size));
            text.setLineSpacing(Math.round(size * 0.18));
            if (text.getLayoutBounds().getHeight() <= comfortableHeight) {
                return text;
            }
        }
        for (int size = comfortableMin - 1; size >= min; size--) {
            text.setFont(BundledFonts.font(preset.quoteFamily(), preset.quoteStyle(), size));
            text.setLineSpacing(Math.round(size * 0.18));
            if (text.getLayoutBounds().getHeight() <= height) {
                break;
            }
        }
        return text;
    }

    private static Text text(String value, Font font, Color fill, double wrappingWidth, TextAlignment alignment) {
        Text text = new Text(value);
        text.setFont(font);
        text.setFill(fill);
        text.setTextOrigin(VPos.TOP);
        text.setTextAlignment(alignment);
        text.setFontSmoothingType(FontSmoothingType.GRAY);
        if (wrappingWidth > 0) {
            text.setWrappingWidth(wrappingWidth);
        }
        return text;
    }
}
