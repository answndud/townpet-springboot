package com.townpet.media;

import com.townpet.media.MediaImageDimensions.ImageDimensions;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.springframework.lang.Nullable;

/** Makes the small version of a photo that lists show. */
final class Thumbnails {
  static final String CONTENT_TYPE = "image/jpeg";

  /** Lists show 36 pixels, which are up to 108 on a phone screen. */
  private static final int LONGEST_SIDE = 160;

  /** Above what the site sends, 1920 by 1920. A larger photo would take too much memory to open. */
  private static final int MAX_PIXELS = 4_000_000;

  private Thumbnails() {}

  /** Empty when the photo needs no small version or cannot be opened. */
  static Optional<byte[]> of(
      byte[] content, @Nullable ImageDimensions size) {
    if (size == null
        || (long) size.width() * size.height() > MAX_PIXELS
        || Math.max(size.width(), size.height()) <= LONGEST_SIDE) {
      return Optional.empty();
    }
    try {
      BufferedImage photo = ImageIO.read(new ByteArrayInputStream(content));
      if (photo == null) return Optional.empty();
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      return ImageIO.write(shrink(photo), "jpg", output)
          ? Optional.of(output.toByteArray())
          : Optional.empty();
    } catch (IOException | RuntimeException exception) {
      return Optional.empty();
    }
  }

  /** Each new pixel is the average of those it replaces, over white where they are transparent. */
  private static BufferedImage shrink(BufferedImage photo) {
    int fromWidth = photo.getWidth();
    int fromHeight = photo.getHeight();
    double scale = (double) LONGEST_SIDE / Math.max(fromWidth, fromHeight);
    int width = Math.max(1, (int) Math.round(fromWidth * scale));
    int height = Math.max(1, (int) Math.round(fromHeight * scale));
    BufferedImage small = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    int[] row = new int[fromWidth];
    for (int y = 0; y < height; y++) {
      long[] red = new long[width];
      long[] green = new long[width];
      long[] blue = new long[width];
      int[] count = new int[width];
      int end = (int) ((long) (y + 1) * fromHeight / height);
      for (int fromY = (int) ((long) y * fromHeight / height); fromY < end; fromY++) {
        photo.getRGB(0, fromY, fromWidth, 1, row, 0, fromWidth);
        for (int fromX = 0; fromX < fromWidth; fromX++) {
          int x = (int) ((long) fromX * width / fromWidth);
          int pixel = row[fromX];
          int alpha = pixel >>> 24;
          int white = 255 * (255 - alpha);
          red[x] += ((pixel >> 16 & 0xff) * alpha + white) / 255;
          green[x] += ((pixel >> 8 & 0xff) * alpha + white) / 255;
          blue[x] += ((pixel & 0xff) * alpha + white) / 255;
          count[x]++;
        }
      }
      for (int x = 0; x < width; x++) {
        long rgb = ((red[x] / count[x]) << 16) | ((green[x] / count[x]) << 8) | (blue[x] / count[x]);
        small.setRGB(x, y, (int) rgb);
      }
    }
    return small;
  }
}
