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
    private static byte[] jpeg(byte[] d) {
        if ((d[0] & 0xff) != 0xff || (d[1] & 0xff) != 0xd8) {
            throw ImageContent.invalid();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        out.write(d, 0, 2);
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
            if (marker == 0xda || marker == 0xd9) {
                out.write(d, i, d.length - i);
                return out.toByteArray();
            }
            int length = ((d[i + 2] & 0xff) << 8) | (d[i + 3] & 0xff);
            if (length < 2 || i + 2 + length > d.length) {
                throw ImageContent.invalid();
            }
            if (keepJpegSegment(marker, d, i + 4, length - 2)) {
                out.write(d, i, length + 2);
            }
            i += 2 + length;
        }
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

    private static byte[] png(byte[] d) {
        if (!Arrays.equals(d, 0, 8, PNG_SIGNATURE, 0, 8)) {
            throw ImageContent.invalid();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length);
        out.write(d, 0, 8);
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

    // EXIF와 XMP 덩어리를 빼고 VP8X 머리말의 표시와 전체 크기를 맞춘다
    private static byte[] webp(byte[] d) {
        if (!startsWith(d, 0, d.length, "RIFF") || !startsWith(d, 8, d.length - 8, "WEBP")) {
            throw ImageContent.invalid();
        }
        ByteBuffer in = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        ByteArrayOutputStream body = new ByteArrayOutputStream(d.length);
        int i = 12;
        int vp8x = -1;
        while (i + 8 <= d.length) {
            String name = new String(d, i, 4, StandardCharsets.US_ASCII);
            long size = Integer.toUnsignedLong(in.getInt(i + 4));
            long end = i + 8 + size + (size & 1);
            if (end > d.length + (size & 1)) {
                throw ImageContent.invalid();
            }
            int stop = (int) Math.min(end, d.length);
            if (!name.equals("EXIF") && !name.equals("XMP ")) {
                if (name.equals("VP8X")) {
                    vp8x = body.size();
                }
                body.write(d, i, stop - i);
            }
            i = stop;
        }
        byte[] chunks = body.toByteArray();
        if (vp8x >= 0) {
            chunks[vp8x + 8] = (byte) (chunks[vp8x + 8] & ~0x0c);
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
