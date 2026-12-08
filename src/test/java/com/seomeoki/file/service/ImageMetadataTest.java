package com.seomeoki.file.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageMetadataTest {

    private static final String SECRET = "GPS 37.5665 126.9780 camera owner";

    @Test
    void jpegLosesExifXmpAndComment() throws Exception {
        byte[] plain = encode("jpg");
        byte[] exif = segment(0xe1, "Exif\0\0" + SECRET);
        byte[] xmp = segment(0xe1, "http://ns.adobe.com/xap/1.0/\0" + SECRET);
        byte[] comment = segment(0xfe, SECRET);
        byte[] dirty = concat(slice(plain, 0, 2), exif, xmp, comment, slice(plain, 2, plain.length));

        byte[] clean = ImageMetadata.strip(dirty, "jpg");

        assertThat(text(clean)).doesNotContain(SECRET);
        assertThat(clean).isEqualTo(plain);
        ImageContent.validate(clean, "jpg");
    }

    @Test
    void jpegLosesMetadataAfterScanAndTrailingBytes() throws Exception {
        byte[] plain = encode("jpg");
        int eoi = plain.length - 2;
        byte[] dirty = concat(slice(plain, 0, eoi), segment(0xe1, "Exif\0\0" + SECRET), segment(0xfe, SECRET),
                slice(plain, eoi, plain.length), bytes(SECRET));

        byte[] clean = ImageMetadata.strip(dirty, "jpg");

        assertThat(text(clean)).doesNotContain(SECRET);
        assertThat(clean).isEqualTo(plain);
        ImageContent.validate(clean, "jpg");
    }

    @Test
    void orientationSurvivesAsOnlyExifTag() throws Exception {
        byte[] tiff = ByteBuffer.allocate(44).order(ByteOrder.BIG_ENDIAN).put(bytes("MM")).putShort((short) 42)
                .putInt(8).putShort((short) 2)
                .putShort((short) 0x010f).putShort((short) 2).putInt(4).put(bytes("Cam\0"))
                .putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) 6).putShort((short) 0)
                .putInt(0).array();
        byte[] jpg = encode("jpg");
        byte[] dirtyJpg = concat(slice(jpg, 0, 2), segment(0xe1, "Exif\0\0" + text(tiff)), slice(jpg, 2, jpg.length));
        byte[] cleanJpg = ImageMetadata.strip(dirtyJpg, "jpg");
        assertThat(text(cleanJpg)).doesNotContain("Cam");
        int app1 = text(cleanJpg).indexOf("Exif\0\0");
        assertThat(app1).isPositive();
        assertThat(ImageMetadata.orientation(slice(cleanJpg, app1 + 6, cleanJpg.length))).isEqualTo(6);
        ImageContent.validate(cleanJpg, "jpg");

        byte[] png = encode("png");
        int iend = png.length - 12;
        byte[] cleanPng = ImageMetadata.strip(concat(slice(png, 0, iend), chunk("eXIf", text(tiff)),
                slice(png, iend, png.length)), "png");
        assertThat(text(cleanPng)).doesNotContain("Cam").contains("eXIf");
        ImageContent.validate(cleanPng, "png");

        byte[] vp8x = new byte[10];
        vp8x[0] = 0x08;
        byte[] cleanWebp = ImageMetadata.strip(riff(chunkLe("VP8X", vp8x), chunkLe("EXIF", tiff)), "webp");
        assertThat(text(cleanWebp)).doesNotContain("Cam").contains("EXIF");
        assertThat(cleanWebp[20] & 0x08).isEqualTo(0x08);
        assertThat(ImageMetadata.orientation(slice(cleanWebp, 38, cleanWebp.length))).isEqualTo(6);
    }

    @Test
    void pngLosesTextAndExifChunks() throws Exception {
        byte[] plain = encode("png");
        int iend = plain.length - 12;
        byte[] dirty = concat(slice(plain, 0, iend), chunk("tEXt", "Comment\0" + SECRET), chunk("eXIf", SECRET),
                slice(plain, iend, plain.length));

        byte[] clean = ImageMetadata.strip(dirty, "png");

        assertThat(text(clean)).doesNotContain(SECRET);
        assertThat(clean).isEqualTo(plain);
        ImageContent.validate(clean, "png");
    }

    @Test
    void gifKeepsLoopExtensionAndDropsCommentAndXmp() throws Exception {
        byte[] plain = encode("gif");
        int header = 13 + ((plain[10] & 0x80) != 0 ? 3 * (1 << ((plain[10] & 0x07) + 1)) : 0);
        byte[] loop = concat(new byte[] {0x21, (byte) 0xff, 11}, "NETSCAPE2.0".getBytes(StandardCharsets.US_ASCII),
                new byte[] {3, 1, 0, 0, 0});
        byte[] xmp = concat(new byte[] {0x21, (byte) 0xff, 11}, "XMP DataXMP".getBytes(StandardCharsets.US_ASCII),
                subBlocks(SECRET));
        byte[] comment = concat(new byte[] {0x21, (byte) 0xfe}, subBlocks(SECRET));
        byte[] dirty = concat(slice(plain, 0, header), loop, xmp, comment, slice(plain, header, plain.length));

        byte[] clean = ImageMetadata.strip(dirty, "gif");

        assertThat(text(clean)).doesNotContain(SECRET).contains("NETSCAPE2.0");
        assertThat(clean).isEqualTo(concat(slice(plain, 0, header), loop, slice(plain, header, plain.length)));
        ImageContent.validate(clean, "gif");
    }

    @Test
    void webpLosesExifAndXmpAndFixesHeader() {
        byte[] vp8x = new byte[10];
        vp8x[0] = 0x0c | 0x02;
        byte[] image = chunkLe("ANIM", new byte[6]);
        byte[] dirty = riff(chunkLe("VP8X", vp8x), image, chunkLe("EXIF", bytes(SECRET)), chunkLe("XMP ", bytes(SECRET + "x")));

        byte[] clean = ImageMetadata.strip(dirty, "webp");

        assertThat(text(clean)).doesNotContain(SECRET);
        byte[] expectedFlags = vp8x.clone();
        expectedFlags[0] = 0x02;
        assertThat(clean).isEqualTo(riff(chunkLe("VP8X", expectedFlags), image));
    }

    private static byte[] encode(String format) throws Exception {
        BufferedImage image = new BufferedImage(4, 3, format.equals("jpg") ? BufferedImage.TYPE_INT_RGB
                : BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format.equals("jpg") ? "jpeg" : format, out);
        byte[] data = out.toByteArray();
        assertThat(ImageIO.read(new ByteArrayInputStream(data))).isNotNull();
        return data;
    }

    private static byte[] segment(int marker, String body) {
        byte[] b = bytes(body);
        return concat(new byte[] {(byte) 0xff, (byte) marker, (byte) ((b.length + 2) >> 8), (byte) (b.length + 2)}, b);
    }

    private static byte[] chunk(String name, String body) {
        byte[] b = bytes(body);
        return ByteBuffer.allocate(12 + b.length).putInt(b.length).put(bytes(name)).put(b).putInt(0).array();
    }

    private static byte[] chunkLe(String name, byte[] body) {
        ByteBuffer out = ByteBuffer.allocate(8 + body.length + (body.length & 1)).order(ByteOrder.LITTLE_ENDIAN);
        return out.put(bytes(name)).putInt(body.length).put(body).array();
    }

    private static byte[] riff(byte[]... chunks) {
        byte[] body = concat(chunks);
        return ByteBuffer.allocate(12 + body.length).order(ByteOrder.LITTLE_ENDIAN)
                .put(bytes("RIFF")).putInt(4 + body.length).put(bytes("WEBP")).put(body).array();
    }

    private static byte[] subBlocks(String body) {
        byte[] b = bytes(body);
        return concat(new byte[] {(byte) b.length}, b, new byte[] {0});
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String text(byte[] d) {
        return new String(d, StandardCharsets.ISO_8859_1);
    }

    private static byte[] slice(byte[] d, int from, int to) {
        return java.util.Arrays.copyOfRange(d, from, to);
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            out.writeBytes(p);
        }
        return out.toByteArray();
    }
}
