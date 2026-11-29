package com.quoter.card;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import javax.imageio.ImageIO;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;

/** Writes pixels to PNG using the JDK's ImageIO, so no javafx-swing dependency is needed. */
public final class PngWriter {

    private PngWriter() {
    }

    public static void write(Image image, Path file) throws IOException {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] argb = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), argb, 0, width);
        write(argb, width, height, file);
    }

    /** Cards are always opaque, so the PNG is written as RGB (smaller files). */
    public static void write(int[] argb, int width, int height, Path file) throws IOException {
        if (argb.length != width * height) {
            throw new IllegalArgumentException("Pixel buffer does not match " + width + "x" + height);
        }
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        buffered.setRGB(0, 0, width, height, argb, 0, width);
        Path temp = file.resolveSibling(file.getFileName() + ".part");
        if (!ImageIO.write(buffered, "png", temp.toFile())) {
            throw new IOException("No PNG encoder available");
        }
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
