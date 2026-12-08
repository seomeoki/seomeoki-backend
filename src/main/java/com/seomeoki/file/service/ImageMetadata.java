package com.seomeoki.file.service;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

// 이미지 파일 구조에서 촬영 정보, 위치, 설명 같은 메타데이터 묶음만 빼낸다
// 픽셀 데이터와 프레임은 다시 압축하지 않고 그대로 옮기므로 화질과 움직임이 바뀌지 않는다
final class ImageMetadata {

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
    private static final Set<String> PNG_DROP = Set.of("eXIf", "tEXt", "zTXt", "iTXt", "tIME");
    private static final Set<String> GIF_KEEP_APPS = Set.of("NETSCAPE2.0", "ANIMEXTS1.0");

    private ImageMetadata() {}

    static byte[] strip(byte[] data, String extension) {
        try {
            return switch (extension) {
                case "jpg" -> jpeg(data);
                case "png" -> png(data);
                case "webp" -> webp(data);
                case "gif" -> gif(data);
                default -> throw ImageContent.invalid();
            };
        } catch (IndexOutOfBoundsException | java.nio.BufferUnderflowException e) {
            throw ImageContent.invalid();
        }
    }

    // APP0 JFIF, APP2 색 프로필, APP14 Adobe 색 변환만 남기고 나머지 APP와 주석은 뺀다
    // 스캔 데이터 뒤에 붙은 구간도 끝까지 확인하고, EOI 뒤에 덧붙은 바이트는 버린다
    // 촬영 방향은 화면 표시에 필요하므로 방향 하나만 담은 EXIF로 바꿔 남긴다
    private static byte[] jpeg(byte[] d) {
        if ((d[0] & 0xff) != 0xff || (d[1] & 0xff) != 0xd8) {
            throw ImageContent.invalid();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        out.write(d, 0, 2);
        int orientation = 1;
        int afterSoi = out.size();
        int i = 2;
        while (true) {
            if ((d[i] & 0xff) != 0xff) {
                throw ImageContent.invalid();
            }
            int marker = d[i + 1] & 0xff;
            if (marker == 0xff) {
                i++;
                continue;
            }
            if (marker == 0xd9) {
                out.write(d, i, 2);
                break;
            }
            int length = ((d[i + 2] & 0xff) << 8) | (d[i + 3] & 0xff);
            if (length < 2 || i + 2 + length > d.length) {
                throw ImageContent.invalid();
            }
            if (marker == 0xe1 && startsWith(d, i + 4, length - 2, "Exif\0\0")) {
                if (orientation == 1) {
                    orientation = orientation(Arrays.copyOfRange(d, i + 10, i + 2 + length));
                }
            }
            if (keepJpegSegment(marker, d, i + 4, length - 2)) {
                out.write(d, i, length + 2);
                // 방향 EXIF는 JFIF 머리말 바로 뒤에 넣는다
                if (marker == 0xe0 && i == 2) {
                    afterSoi = out.size();
                }
            }
            i += 2 + length;
            if (marker == 0xda) {
                int end = scanEnd(d, i);
                out.write(d, i, end - i);
                i = end;
            }
        }
        byte[] cleaned = out.toByteArray();
        byte[] exif = orientationExif(orientation);
        if (exif == null) {
            return cleaned;
        }
        byte[] segment = new byte[exif.length + 10];
        segment[0] = (byte) 0xff;
        segment[1] = (byte) 0xe1;
        segment[2] = (byte) ((exif.length + 8) >> 8);
        segment[3] = (byte) (exif.length + 8);
        System.arraycopy("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), 0, segment, 4, 6);
        System.arraycopy(exif, 0, segment, 10, exif.length);
        ByteArrayOutputStream withOrientation = new ByteArrayOutputStream(cleaned.length + segment.length);
        withOrientation.write(cleaned, 0, afterSoi);
        withOrientation.writeBytes(segment);
        withOrientation.write(cleaned, afterSoi, cleaned.length - afterSoi);
        return withOrientation.toByteArray();
    }

    // 압축 데이터 안의 FF 00과 RST 표시는 건너뛰고 다음 구간 표시가 나오는 위치를 찾는다
    private static int scanEnd(byte[] d, int i) {
        while (i + 1 < d.length) {
            if ((d[i] & 0xff) == 0xff) {
                int next = d[i + 1] & 0xff;
                if (next != 0x00 && next != 0xff && (next < 0xd0 || next > 0xd7)) {
                    return i;
                }
                if (next == 0xff) {
                    i++;
                    continue;
                }
                i += 2;
                continue;
            }
            i++;
        }
        throw ImageContent.invalid();
    }

    private static boolean keepJpegSegment(int marker, byte[] d, int start, int size) {
        if (marker == 0xfe) {
            return false;
        }
        if (marker < 0xe0 || marker > 0xef) {
            return true;
        }
        if (marker == 0xe0 || marker == 0xee) {
            return true;
        }
        return marker == 0xe2 && startsWith(d, start, size, "ICC_PROFILE\0");
    }

    // TIFF 형식 EXIF의 첫 IFD에서 방향 값을 읽는다. 읽지 못하면 기본 방향 1
    static int orientation(byte[] tiff) {
        try {
            int base = startsWith(tiff, 0, tiff.length, "Exif\0\0") ? 6 : 0;
            ByteOrder order;
            if (tiff[base] == 'I' && tiff[base + 1] == 'I') {
                order = ByteOrder.LITTLE_ENDIAN;
            } else if (tiff[base] == 'M' && tiff[base + 1] == 'M') {
                order = ByteOrder.BIG_ENDIAN;
            } else {
                return 1;
            }
            ByteBuffer b = ByteBuffer.wrap(tiff).order(order);
            int ifd = base + b.getInt(base + 4);
            int count = Short.toUnsignedInt(b.getShort(ifd));
            for (int n = 0; n < count; n++) {
                int entry = ifd + 2 + 12 * n;
                if (Short.toUnsignedInt(b.getShort(entry)) == 0x0112) {
                    int value = Short.toUnsignedInt(b.getShort(entry + 8));
                    return value >= 1 && value <= 8 ? value : 1;
                }
            }
        } catch (RuntimeException e) {
            return 1;
        }
        return 1;
    }

    // 방향 태그 하나만 담은 TIFF 형식 EXIF. 기본 방향이면 null
    static byte[] orientationExif(int orientation) {
        if (orientation <= 1) {
            return null;
        }
        return ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8)
                .putShort((short) 1)
                .putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation).putShort((short) 0)
                .putInt(0).array();
    }

    private static byte[] png(byte[] d) {
        if (!Arrays.equals(d, 0, 8, PNG_SIGNATURE, 0, 8)) {
            throw ImageContent.invalid();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        out.write(d, 0, 8);
        int orientation = 1;
        ByteBuffer png = ByteBuffer.wrap(d);
        png.position(8);
        while (png.remaining() >= 12) {
            int start = png.position();
            int length = png.getInt();
            String name = new String(d, start + 4, 4, StandardCharsets.US_ASCII);
            if (length < 0 || length > png.remaining() - 8) {
                throw ImageContent.invalid();
            }
            int end = start + 12 + length;
            if (name.equals("eXIf")) {
                orientation = orientation(Arrays.copyOfRange(d, start + 8, start + 8 + length));
            }
            if (name.equals("IEND")) {
                byte[] exif = orientationExif(orientation);
                if (exif != null) {
                    out.writeBytes(pngChunk("eXIf", exif));
                }
            }
            if (!PNG_DROP.contains(name)) {
                out.write(d, start, end - start);
            }
            if (name.equals("IEND")) {
                return out.toByteArray();
            }
            png.position(end);
        }
        throw ImageContent.invalid();
    }

    private static byte[] pngChunk(String name, byte[] data) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(name.getBytes(StandardCharsets.US_ASCII));
        crc.update(data);
        return ByteBuffer.allocate(12 + data.length).putInt(data.length)
                .put(name.getBytes(StandardCharsets.US_ASCII)).put(data).putInt((int) crc.getValue()).array();
    }

    // EXIF와 XMP 덩어리를 빼고 VP8X 머리말의 표시와 전체 크기를 맞춘다
    private static byte[] webp(byte[] d) {
        if (!startsWith(d, 0, d.length, "RIFF") || !startsWith(d, 8, d.length - 8, "WEBP")) {
            throw ImageContent.invalid();
        }
        ByteBuffer in = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        ByteArrayOutputStream body = new ByteArrayOutputStream(d.length);
        int i = 12;
        int vp8x = -1;
        int orientation = 1;
        while (i + 8 <= d.length) {
            String name = new String(d, i, 4, StandardCharsets.US_ASCII);
            long size = Integer.toUnsignedLong(in.getInt(i + 4));
            long end = i + 8 + size + (size & 1);
            if (end > d.length + (size & 1)) {
                throw ImageContent.invalid();
            }
            int stop = (int) Math.min(end, d.length);
            if (name.equals("EXIF")) {
                orientation = orientation(Arrays.copyOfRange(d, i + 8, (int) Math.min(i + 8 + size, d.length)));
            }
            if (!name.equals("EXIF") && !name.equals("XMP ")) {
                if (name.equals("VP8X")) {
                    vp8x = body.size();
                }
                body.write(d, i, stop - i);
            }
            i = stop;
        }
        byte[] exif = vp8x >= 0 ? orientationExif(orientation) : null;
        if (exif != null) {
            ByteBuffer chunk = ByteBuffer.allocate(8 + exif.length).order(ByteOrder.LITTLE_ENDIAN);
            body.writeBytes(chunk.put("EXIF".getBytes(StandardCharsets.US_ASCII)).putInt(exif.length).put(exif).array());
        }
        byte[] chunks = body.toByteArray();
        if (vp8x >= 0) {
            chunks[vp8x + 8] = (byte) ((chunks[vp8x + 8] & ~0x0c) | (exif != null ? 0x08 : 0));
        }
        ByteBuffer out = ByteBuffer.allocate(12 + chunks.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put(d, 0, 4).putInt(4 + chunks.length).put(d, 8, 4).put(chunks);
        return out.array();
    }

    // 주석 확장과 움직임 정보가 아닌 응용 확장(XMP 등)을 빼고 프레임 블록은 그대로 옮긴다
    private static byte[] gif(byte[] d) {
        if (!startsWith(d, 0, d.length, "GIF87a") && !startsWith(d, 0, d.length, "GIF89a")) {
            throw ImageContent.invalid();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        int i = 13;
        if ((d[10] & 0x80) != 0) {
            i += 3 * (1 << ((d[10] & 0x07) + 1));
        }
        out.write(d, 0, i);
        while (true) {
            int block = d[i] & 0xff;
            if (block == 0x3b) {
                out.write(0x3b);
                return out.toByteArray();
            }
            int start = i;
            if (block == 0x21) {
                int label = d[i + 1] & 0xff;
                boolean keep = label != 0xfe;
                if (label == 0xff) {
                    int size = d[i + 2] & 0xff;
                    keep = size >= 11 && GIF_KEEP_APPS.contains(new String(d, i + 3, 11, StandardCharsets.US_ASCII));
                }
                i = skipSubBlocks(d, i + 2);
                if (keep) {
                    out.write(d, start, i - start);
                }
            } else if (block == 0x2c) {
                int flags = d[i + 9] & 0xff;
                i += 10;
                if ((flags & 0x80) != 0) {
                    i += 3 * (1 << ((flags & 0x07) + 1));
                }
                i = skipSubBlocks(d, i + 1);
                out.write(d, start, i - start);
            } else {
                throw ImageContent.invalid();
            }
        }
    }

    private static int skipSubBlocks(byte[] d, int i) {
        while (true) {
            int size = d[i] & 0xff;
            i += 1 + size;
            if (size == 0) {
                return i;
            }
            if (i > d.length) {
                throw ImageContent.invalid();
            }
        }
    }

    private static boolean startsWith(byte[] d, int start, int size, String text) {
        byte[] t = text.getBytes(StandardCharsets.ISO_8859_1);
        return size >= t.length && start + t.length <= d.length && Arrays.equals(d, start, start + t.length, t, 0, t.length);
    }
}
