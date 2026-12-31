package com.townpet.media;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PhotoLocationTest {
  private static final int ORIENTATION = 0x0112;
  private static final int GPS = 0x8825;

  @Test
  void findsTheLocationInEveryPlaceAPhotoKeepsIt() {
    for (ByteOrder order : new ByteOrder[] {ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN}) {
      assertThat(PhotoLocation.isIn(file("Exif\0\0", exif(order, ORIENTATION, GPS)))).isTrue();
      assertThat(PhotoLocation.isIn(file("eXIf", exif(order, GPS)))).isTrue();
    }
    byte[] second =
        join(file("Exif\0\0", exif(ByteOrder.BIG_ENDIAN, ORIENTATION)),
            file("Exif\0\0", exif(ByteOrder.BIG_ENDIAN, GPS)));
    assertThat(PhotoLocation.isIn(second)).isTrue();
    assertThat(PhotoLocation.isIn(file("<exif:GPSLatitude>37,33N", new byte[0]))).isTrue();
  }

  @Test
  void acceptsHarmlessAndBrokenMetadata() {
    assertThat(PhotoLocation.isIn(file("Exif\0\0", exif(ByteOrder.BIG_ENDIAN, ORIENTATION))))
        .isFalse();
    assertThat(PhotoLocation.isIn(file("Exif\0\0", new byte[0]))).isFalse();
    byte[] farDirectory = exif(ByteOrder.BIG_ENDIAN, GPS);
    ByteBuffer.wrap(farDirectory).putInt(4, -1);
    assertThat(PhotoLocation.isIn(file("Exif\0\0", farDirectory))).isFalse();
    byte[] cut = java.util.Arrays.copyOf(exif(ByteOrder.BIG_ENDIAN, ORIENTATION, GPS), 12);
    assertThat(PhotoLocation.isIn(join("Exif\0\0".getBytes(StandardCharsets.US_ASCII), cut)))
        .isFalse();
    assertThat(PhotoLocation.isIn(new byte[0])).isFalse();
  }

  private static byte[] exif(ByteOrder order, int... tags) {
    ByteBuffer exif = ByteBuffer.allocate(10 + tags.length * 12).order(order);
    exif.put((byte) (order == ByteOrder.BIG_ENDIAN ? 'M' : 'I'));
    exif.put((byte) (order == ByteOrder.BIG_ENDIAN ? 'M' : 'I'));
    exif.putShort((short) 42).putInt(8).putShort((short) tags.length);
    for (int tag : tags) exif.putShort((short) tag).putShort((short) 4).putInt(1).putInt(0);
    return exif.array();
  }

  private static byte[] file(String marker, byte[] metadata) {
    return join(
        new byte[] {(byte) 0xff, (byte) 0xd8, 'x'},
        marker.getBytes(StandardCharsets.US_ASCII),
        metadata,
        new byte[] {0, 1, 2});
  }

  private static byte[] join(byte[]... parts) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    for (byte[] part : parts) output.writeBytes(part);
    return output.toByteArray();
  }
}
