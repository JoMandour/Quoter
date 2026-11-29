package com.quoter.ui;

import java.util.ArrayList;
import java.util.List;

import com.quoter.fonts.BundledFonts;
import com.quoter.fonts.BundledFonts.Family;
import com.quoter.fonts.BundledFonts.Style;
import com.quoter.model.Quote;

import javafx.geometry.VPos;
import javafx.print.PageLayout;
import javafx.print.PrinterJob;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.stage.Window;

/**
 * Formats quotes onto clean broadsheet pages (quote and attribution only,
 * never private reflections) and sends them to the system printer.
 */
public final class PrintSheet {

    private static final Color PAPER = Color.WHITE;
    private static final Color INK = Color.web("#1A1A1A");
    private static final Color MUTED = Color.web("#5C584F");
    private static final Color RULE = Color.web("#C8C3B8");

    private PrintSheet() {
    }

    public static void print(Window owner, List<Quote> quotes) {
        if (quotes.isEmpty()) {
            Dialogs.showInfo("Print quote sheet", "There are no quotes to print.");
            return;
        }
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            Dialogs.showInfo("No printer", "No printer is configured on this system.");
            return;
        }
        if (!job.showPrintDialog(owner)) {
            return;
        }
        PageLayout layout = job.getJobSettings().getPageLayout();
        List<Pane> pages = buildPages(quotes, layout.getPrintableWidth(), layout.getPrintableHeight());
        boolean printedAll = true;
        for (Pane page : pages) {
            if (!job.printPage(layout, page)) {
                printedAll = false;
                break;
            }
        }
        if (printedAll) {
            job.endJob();
        }
    }

    /** Lays out quotes across printable pages without splitting a quote across page breaks. */
    public static List<Pane> buildPages(List<Quote> quotes, double printableWidth, double printableHeight) {
        double marginX = Math.round(printableWidth * 0.06);
        double marginTop = Math.round(printableHeight * 0.05);
        double marginBottom = Math.round(printableHeight * 0.06);
        double contentWidth = Math.max(120, printableWidth - 2 * marginX);
        double footerReserve = 24;
        double maxBottom = printableHeight - marginBottom - footerReserve;

        Font titleFont = BundledFonts.font(Family.PLEX_SERIF, Style.BOLD, 16);
        Font subtitleFont = BundledFonts.font(Family.LATO, Style.REGULAR, 9);
        Font quoteFont = BundledFonts.font(Family.PLEX_SERIF, Style.REGULAR, 10.5);
        Font metaFont = BundledFonts.font(Family.PLEX_SERIF, Style.ITALIC, 9);
        Font footerFont = BundledFonts.font(Family.LATO, Style.REGULAR, 8.5);

        List<Pane> pages = new ArrayList<>();
        Pane page = newPage(printableWidth, printableHeight);
        double y = marginTop;

        Text masthead = makeText("QUOTER", titleFont, INK, 0);
        masthead.setX(marginX);
        masthead.setY(y);
        page.getChildren().add(masthead);
        y += masthead.getLayoutBounds().getHeight() + 2;

        String summary = quotes.size() + (quotes.size() == 1 ? " quote" : " quotes");
        Text subtitle = makeText("Commonplace Sheet \u00B7 " + summary, subtitleFont, MUTED, 0);
        subtitle.setX(marginX);
        subtitle.setY(y);
        page.getChildren().add(subtitle);
        y += subtitle.getLayoutBounds().getHeight() + 10;

        Line headerRule = new Line(marginX, y, printableWidth - marginX, y);
        headerRule.setStroke(INK);
        headerRule.setStrokeWidth(1.0);
        page.getChildren().add(headerRule);
        y += 16;

        int onPage = 0;
        for (Quote quote : quotes) {
            Text quoteText = makeText("\u201C" + quote.quote().strip() + "\u201D", quoteFont, INK, contentWidth);
            quoteText.setLineSpacing(2.5);
            double quoteHeight = quoteText.getLayoutBounds().getHeight();

            String attribution = quote.attribution().isBlank() ? quote.category() : quote.attribution();
            Text metaText = attribution.isBlank() ? null
                    : makeText("\u2014 " + attribution, metaFont, MUTED, contentWidth);
            double metaHeight = metaText == null ? 0 : metaText.getLayoutBounds().getHeight();
            double gap = metaText == null ? 0 : 4;
            double dividerGap = 18;
            double itemHeight = quoteHeight + gap + metaHeight + dividerGap;

            if (onPage > 0 && y + itemHeight > maxBottom) {
                pages.add(page);
                page = newPage(printableWidth, printableHeight);
                y = marginTop;
                onPage = 0;
            }

            if (onPage > 0) {
                Line divider = new Line(marginX, y - 9, printableWidth - marginX, y - 9);
                divider.setStroke(RULE);
                divider.setStrokeWidth(0.6);
                page.getChildren().add(divider);
            }

            quoteText.setX(marginX);
            quoteText.setY(y);
            page.getChildren().add(quoteText);
            y += quoteHeight + gap;

            if (metaText != null) {
                metaText.setX(marginX);
                metaText.setY(y);
                page.getChildren().add(metaText);
                y += metaHeight;
            }
            y += dividerGap;
            onPage++;
        }
        pages.add(page);

        int total = pages.size();
        for (int i = 0; i < total; i++) {
            Pane current = pages.get(i);
            Text pageNumber = makeText((i + 1) + " / " + total, footerFont, MUTED, contentWidth);
            pageNumber.setTextAlignment(TextAlignment.RIGHT);
            pageNumber.setX(marginX);
            pageNumber.setY(printableHeight - marginBottom - 12);
            current.getChildren().add(pageNumber);
        }
        return pages;
    }

    private static Pane newPage(double width, double height) {
        Pane page = new Pane();
        page.setMinSize(width, height);
        page.setPrefSize(width, height);
        page.setMaxSize(width, height);
        page.getChildren().add(new Rectangle(width, height, PAPER));
        return page;
    }

    private static Text makeText(String value, Font font, Color fill, double wrappingWidth) {
        Text text = new Text(value);
        text.setFont(font);
        text.setFill(fill);
        text.setTextOrigin(VPos.TOP);
        if (wrappingWidth > 0) {
            text.setWrappingWidth(wrappingWidth);
        }
        return text;
    }
}
