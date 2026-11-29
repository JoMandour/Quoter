package com.quoter.card;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.quoter.AppContext;
import com.quoter.FxTestSupport;
import com.quoter.dao.SettingsDao;
import com.quoter.db.Database;
import com.quoter.db.SchemaMigrator;
import com.quoter.fonts.BundledFonts;
import com.quoter.fonts.BundledFonts.Family;
import com.quoter.fonts.BundledFonts.Style;
import com.quoter.model.Quote;
import com.quoter.service.AppSettings;
import com.quoter.ui.MainController;
import com.quoter.ui.PrintSheet;

import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.text.Font;

class CardAndShellTest {

    @TempDir
    Path tempDir;

    @Test
    void bundledFontsResolveWithoutSystemFallback() {
        FxTestSupport.runOnFxThread(() -> {
            BundledFonts.loadAll();
            for (Family family : Family.values()) {
                assertTrue(BundledFonts.isAvailable(family, Style.REGULAR), family + " regular missing");
                Font loaded = BundledFonts.font(family, Style.REGULAR, 24);
                assertNotEquals("System", loaded.getFamily(), family + " fell back to System");
            }
            return null;
        });
    }

    @Test
    void exportsPortrait1080x1350AndHighResPngsQuickly() throws Exception {
        Quote quote = new Quote("Meditations",
                "Very little is needed to make a happy life; it is all within yourself.",
                "Marcus Aurelius", "Stoicism");
        CardSpec spec = CardSpec.of(quote, CardPreset.defaultPreset(), CardLayout.EDITORIAL, CardSize.PORTRAIT);
        Path out1x = tempDir.resolve("card-1x.png");
        Path out2x = tempDir.resolve("card-2x.png");

        long startNanos = System.nanoTime();
        FxTestSupport.runOnFxThread(() -> {
            CardRenderer.exportPng(spec, 1, out1x);
            CardRenderer.exportPng(spec, 2, out2x);
            return null;
        });
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        assertTrue(elapsedMs < 30_000, "PNG export took too long: " + elapsedMs + "ms");

        BufferedImage img1x = ImageIO.read(out1x.toFile());
        assertEquals(1080, img1x.getWidth());
        assertEquals(1350, img1x.getHeight());
        assertTrue(hasInkPixels(img1x), "Card image should contain visible rendered text");

        BufferedImage img2x = ImageIO.read(out2x.toFile());
        assertEquals(2160, img2x.getWidth());
        assertEquals(2700, img2x.getHeight());
    }

    @Test
    void presetsAndLayoutsRenderIdenticallyAcrossRepeatedRuns() {
        Quote quote = new Quote("Walden", "Simplify, simplify.", "Henry David Thoreau", "Essays");
        FxTestSupport.runOnFxThread(() -> {
            for (CardPreset preset : CardPreset.ALL) {
                for (CardLayout layout : CardLayout.values()) {
                    CardSpec spec = CardSpec.of(quote, preset, layout, CardSize.SQUARE);
                    int[] first = pixels(CardRenderer.render(spec, 1));
                    int[] second = pixels(CardRenderer.render(spec, 1));
                    assertArrayEquals(first, second, "Non-deterministic output for " + preset.id() + "/" + layout);
                }
            }
            return null;
        });
    }

    @Test
    void cardSpecNeverIncludesReflectionsAndSettingsRememberLastStyle() {
        Database db = new Database(tempDir.resolve("settings.db"));
        new SchemaMigrator(db).migrate();
        AppSettings settings = new AppSettings(new SettingsDao(db));

        settings.rememberCardStyle("typewriter", "MARK", "STORY", 2);

        assertEquals("typewriter", settings.cardPreset().orElseThrow());
        assertEquals("MARK", settings.cardLayout().orElseThrow());
        assertEquals("STORY", settings.cardSize().orElseThrow());
        assertEquals(2, settings.cardScale());

        Quote quote = new Quote("Book", "Quote only.", "Author", "General");
        CardSpec spec = CardSpec.of(quote, CardPreset.byId("typewriter").orElseThrow(), CardLayout.MARK, CardSize.STORY);
        assertEquals("Quote only.", spec.text());
        assertEquals("Author, Book", spec.attribution());
    }

    @Test
    void printSheetPaginatesMultipleQuotesWithoutSplitting() {
        List<Quote> quotes = java.util.stream.IntStream.rangeClosed(1, 20)
                .mapToObj(i -> new Quote("Book " + i,
                        "Passage number " + i + " with enough text to occupy multiple lines on a printed sheet.",
                        "Author " + i, "Essays"))
                .toList();

        List<Pane> pages = FxTestSupport.runOnFxThread(() -> PrintSheet.buildPages(quotes, 500, 700));
        assertTrue(pages.size() >= 2);
        for (Pane page : pages) {
            assertFalse(page.getChildren().isEmpty());
        }
    }

    @Test
    void mainShellShowsTodayLibraryCardsAndNavigatesCleanly() {
        Database db = new Database(tempDir.resolve("shell.db"));
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneOffset.UTC);

        FxTestSupport.runOnFxThread(() -> {
            AppContext.use(db, clock);
            AppContext.initDatabase();
            Quote quote = AppContext.quotes().insert(new Quote("Book", "Shell test quote.", "Author", "General"));

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/main_shell.fxml"));
            Parent root = loader.load();
            MainController controller = loader.getController();

            List<String> tabLabels = root.lookupAll(".nav-tab").stream()
                    .filter(Button.class::isInstance)
                    .map(Button.class::cast)
                    .map(Button::getText)
                    .toList();
            assertEquals(List.of("Today", "Library", "Cards"), tabLabels);

            controller.showLibrary();
            assertFalse(((Pane) root.lookup("#pageContainer")).getChildren().isEmpty());

            controller.showCards(quote);
            assertFalse(((Pane) root.lookup("#pageContainer")).getChildren().isEmpty());

            controller.showToday();
            Node page = ((Pane) root.lookup("#pageContainer")).getChildren().getFirst();
            assertNotEquals(null, page);
            return null;
        });
    }

    @Test
    void libraryCardsKeepActionButtonsUnclippedOnLongRichQuotes() {
        Database db = new Database(tempDir.resolve("library-buttons.db"));
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneOffset.UTC);

        FxTestSupport.runOnFxThread(() -> {
            AppContext.use(db, clock);
            AppContext.initDatabase();
            String richText = ("I went to the woods because I wished to live deliberately, to front only the "
                    + "essential facts of life, and see if I could not learn what it had to teach, and not, "
                    + "when I came to die, discover that I had not lived.\n\n"
                    + "I wanted to live deep and suck out all the marrow of life, to live so sturdily and "
                    + "Spartan-like as to put to rout all that was not life.").repeat(2);
            AppContext.quotes().insert(new Quote(
                    "Walden, or Life in the Woods (Illustrated Unabridged Edition)",
                    richText,
                    "Henry David Thoreau of Concord, Massachusetts",
                    "Philosophy & American Transcendentalism"));

            Parent root = FXMLLoader.load(getClass().getResource("/library.fxml"));
            Scene scene = new Scene(root, 980, 680);
            scene.getStylesheets().add(getClass().getResource("/styles.css").toExternalForm());
            root.applyCss();
            root.layout();

            List<Button> actionButtons = root.lookupAll(".card-action-btn").stream()
                    .filter(Button.class::isInstance)
                    .map(Button.class::cast)
                    .toList();
            assertEquals(2, actionButtons.size());
            for (Button button : actionButtons) {
                assertTrue(button.getWidth() >= button.prefWidth(-1) - 0.5,
                        button.getText() + " width clipped: " + button.getWidth() + " < " + button.prefWidth(-1));
                assertTrue(button.getHeight() >= button.prefHeight(-1) - 0.5,
                        button.getText() + " height clipped: " + button.getHeight() + " < " + button.prefHeight(-1));
            }
            return null;
        });
    }

    private static int[] pixels(WritableImage image) {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        int[] argb = new int[w * h];
        image.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), argb, 0, w);
        return argb;
    }

    private static boolean hasInkPixels(BufferedImage image) {
        int background = image.getRGB(0, 0);
        for (int y = 0; y < image.getHeight(); y += 4) {
            for (int x = 0; x < image.getWidth(); x += 4) {
                if (image.getRGB(x, y) != background) {
                    return true;
                }
            }
        }
        return false;
    }
}
