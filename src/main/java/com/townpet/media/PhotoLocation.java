package com.townpet.media;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Finds the place a photo was taken in its metadata. The site draws photos again before it sends
 * them, which drops the metadata, but a file sent another way arrives as it is. Harmless metadata
 * passes, because Safari adds some to the photos it draws.
 */
final class PhotoLocation {
  private static final byte[] JPEG_EXIF = ascii("Exif\0\0");
  private static final byte[] PNG_EXIF = ascii("eXIf");
  private static final byte[] XMP_LATITUDE = ascii("GPSLatitude");
  // How some editors keep EXIF in a PNG: as encoded text, which is not worth reading.
  private static final byte[] PNG_RAW_PROFILE = ascii("Raw profile type ");
  private static final int GPS_DIRECTORY_TAG = 0x8825;

  private PhotoLocation() {}

  static boolean isIn(byte[] content) {
    return indexOf(content, XMP_LATITUDE, 0) >= 0
        || indexOf(content, PNG_RAW_PROFILE, 0) >= 0
        || exifHasLocation(content, JPEG_EXIF)
        || exifHasLocation(content, PNG_EXIF);
  }

  /** Every occurrence counts: a phone photo can hold a second picture with metadata of its own. */
  private static boolean exifHasLocation(byte[] content, byte[] marker) {
    for (int at = indexOf(content, marker, 0); at >= 0; at = indexOf(content, marker, at + 1)) {
      if (hasGpsDirectory(content, at + marker.length)) return true;
    }
    return false;
  }

  private static boolean hasGpsDirectory(byte[] content, int start) {
    if (content.length - start < 8) return false;
    ByteBuffer exif = ByteBuffer.wrap(content, start, content.length - start).slice();
    short order = exif.getShort(0);
    if (order == 0x4949) exif.order(ByteOrder.LITTLE_ENDIAN);
    else if (order != 0x4d4d) return false;
    if (exif.getShort(2) != 42) return false;
    long directory = Integer.toUnsignedLong(exif.getInt(4));
    if (directory + 2 > exif.limit()) return false;
    int entries = Short.toUnsignedInt(exif.getShort((int) directory));
    for (int entry = 0; entry < entries; entry++) {
      long at = directory + 2 + entry * 12L;
      if (at + 2 > exif.limit()) return false;
      if (Short.toUnsignedInt(exif.getShort((int) at)) == GPS_DIRECTORY_TAG) return true;
    }
    return false;
  }

  private static int indexOf(byte[] content, byte[] wanted, int from) {
    for (int at = from; at <= content.length - wanted.length; at++) {
      int same = 0;
      while (same < wanted.length && content[at + same] == wanted[same]) same++;
      if (same == wanted.length) return at;
    }
    return -1;
  }

  private static byte[] ascii(String text) {
    return text.getBytes(StandardCharsets.US_ASCII);
  }
}
