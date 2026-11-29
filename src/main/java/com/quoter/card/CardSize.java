package com.quoter.card;

/** Output sizes in pixels at 1&times; scale. */
public enum CardSize {
    PORTRAIT("Portrait 4:5", 1080, 1350),
    SQUARE("Square 1:1", 1080, 1080),
    STORY("Story 9:16", 1080, 1920),
    LANDSCAPE("Landscape 16:9", 1600, 900);

    private final String label;
    private final int width;
    private final int height;

    CardSize(String label, int width, int height) {
        this.label = label;
        this.width = width;
        this.height = height;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    @Override
    public String toString() {
        return label + "  \u00B7  " + width + "\u00D7" + height;
    }
}
