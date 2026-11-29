package com.quoter.fonts;

import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;

/**
 * Loads the fonts shipped inside the jar (all SIL Open Font License) so the UI
 * and, above all, exported cards look the same on every machine regardless of
 * which fonts happen to be installed.
 *
 * <p>Fonts are addressed by their exact face name ("IBM Plex Serif Italic"),
 * never by fuzzy family/weight matching, so the same file is always used.
 */
public final class BundledFonts {

    private static final Logger LOG = Logger.getLogger(BundledFonts.class.getName());

    public enum Family {
        PLEX_SERIF("ibmplexserif", "IBMPlexSerif", "IBM Plex Serif"),
        OLD_STANDARD("oldstandardtt", "OldStandard", "Old Standard TT"),
        COURIER_PRIME("courierprime", "CourierPrime", "Courier Prime"),
        LATO("lato", "Lato", "Lato");

        private final String folder;
        private final String filePrefix;
        private final String familyName;

        Family(String folder, String filePrefix, String familyName) {
            this.folder = folder;
            this.filePrefix = filePrefix;
            this.familyName = familyName;
        }

        public String familyName() {
            return familyName;
        }
    }

    public enum Style {
        REGULAR("Regular"),
        ITALIC("Italic"),
        BOLD("Bold");

        private final String suffix;

        Style(String suffix) {
            this.suffix = suffix;
        }
    }

    private static final Map<Family, Map<Style, String>> FACE_NAMES = new EnumMap<>(Family.class);
    private static boolean loaded;

    private BundledFonts() {
    }

    /** Idempotent; call once at startup on any thread. */
    public static synchronized void loadAll() {
        if (loaded) {
            return;
        }
        for (Family family : Family.values()) {
            Map<Style, String> faces = new EnumMap<>(Style.class);
            for (Style style : Style.values()) {
                String resource = "/fonts/" + family.folder + "/" + family.filePrefix + "-" + style.suffix + ".ttf";
                try (InputStream stream = BundledFonts.class.getResourceAsStream(resource)) {
                    if (stream == null) {
                        continue;
                    }
                    Font font = Font.loadFont(stream, 12);
                    if (font != null) {
                        faces.put(style, font.getName());
                    } else {
                        LOG.warning(() -> "JavaFX could not load " + resource);
                    }
                } catch (IOException e) {
                    LOG.log(Level.WARNING, "Could not read " + resource, e);
                }
            }
            FACE_NAMES.put(family, faces);
        }
        loaded = true;
        LOG.fine(() -> "Bundled fonts: " + FACE_NAMES);
    }

    /**
     * The exact bundled face, falling back to family+weight/posture if DirectWrite
     * did not match the face name directly, or to the family's regular face.
     */
    public static synchronized Font font(Family family, Style style, double size) {
        loadAll();
        Map<Style, String> faces = FACE_NAMES.getOrDefault(family, Map.of());
        String name = faces.getOrDefault(style, faces.get(Style.REGULAR));
        if (name == null) {
            LOG.warning(() -> "Bundled font missing: " + family + " " + style + "; using system serif.");
            return Font.font("Serif", size);
        }
        Font candidate = new Font(name, size);
        if ("System".equalsIgnoreCase(candidate.getFamily())) {
            Style resolvedStyle = faces.containsKey(style) ? style : Style.REGULAR;
            FontWeight weight = resolvedStyle == Style.BOLD ? FontWeight.BOLD : FontWeight.NORMAL;
            FontPosture posture = resolvedStyle == Style.ITALIC ? FontPosture.ITALIC : FontPosture.REGULAR;
            candidate = Font.font(family.familyName(), weight, posture, size);
        }
        return candidate;
    }

    public static synchronized boolean isAvailable(Family family, Style style) {
        loadAll();
        return FACE_NAMES.getOrDefault(family, Map.of()).containsKey(style);
    }
}
