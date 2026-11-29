package com.quoter.card;

/** How the quote is arranged on the card. */
public enum CardLayout {
    CENTERED("Centered"),
    EDITORIAL("Editorial"),
    MARK("Big mark");

    private final String label;

    CardLayout(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
