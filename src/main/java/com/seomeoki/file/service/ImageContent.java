package com.seomeoki.file.service;

import com.seomeoki.common.ApiException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.HttpStatus;

final class ImageContent {

    private static final long MAX_FRAME_PIXELS = 16_000_000;
    private static final long MAX_TOTAL_PIXELS = 32_000_000;
    private static final int MAX_FRAMES = 256;

    private ImageContent() {}

    static void validate(byte[] data, String extension) {
        validate(data, extension, MAX_FRAME_PIXELS, MAX_TOTAL_PIXELS);
    }

    static void validate(byte[] data, String extension, long frameLimit, long totalLimit) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw invalid();
            }
            ImageReader reader = readers.next();
            try {
                String format = extension.equals("jpg") ? "jpeg" : extension;
                if (!format.equalsIgnoreCase(reader.getFormatName())) {
                    throw invalid();
                }
                if (extension.equals("png")) {
                    requireStaticPng(data);
                }
                long canvas = canvasPixels(data, extension);
                if (canvas > frameLimit) {
                    throw invalid();
                }
                reader.setInput(input, false, true);
                int frames = reader.getNumImages(true);
                if (frames < 1 || frames > MAX_FRAMES) {
                    throw invalid();
                }
                long total = 0;
                for (int i = 0; i < frames; i++) {
                    long pixels = (long) reader.getWidth(i) * reader.getHeight(i);
                    total += Math.max(pixels, canvas);
                    if (pixels < 1 || pixels > frameLimit || total > totalLimit) {
                        throw invalid();
                    }
                    reader.read(i).flush();
                }
            } finally {
                reader.dispose();
            }
        } catch (ApiException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw invalid();
        }
    }

    private static long canvasPixels(byte[] data, String format) {
        ByteBuffer bytes = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (format.equals("gif")) {
            long width = Short.toUnsignedInt(bytes.getShort(6));
            long height = Short.toUnsignedInt(bytes.getShort(8));
            return width * height;
        }
        if (format.equals("webp") && data.length >= 30
                && new String(data, 12, 4, StandardCharsets.US_ASCII).equals("VP8X")) {
            long width = 1L + (bytes.getInt(24) & 0xffffff);
            long height = 1L + ((bytes.getInt(26) >>> 8) & 0xffffff);
            return width * height;
        }
        return 0;
    }

    // 기본 PNG 디코더가 읽지 않는 애니메이션 프레임은 공개하지 않는다
    private static void requireStaticPng(byte[] data) {
        ByteBuffer png = ByteBuffer.wrap(data);
        png.position(8);
        while (png.remaining() >= 12) {
            int length = png.getInt();
            byte[] name = new byte[4];
            png.get(name);
            String chunk = new String(name, StandardCharsets.US_ASCII);
            if (length < 0 || length > png.remaining() - 4
                    || chunk.equals("acTL") || chunk.equals("fcTL") || chunk.equals("fdAT")) {
                throw invalid();
            }
            png.position(png.position() + length + 4);
            if (chunk.equals("IEND")) {
                if (length != 0 || png.hasRemaining()) {
                    throw invalid();
                }
                return;
            }
        }
        throw invalid();
    }

    static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE",
                "파일 크기와 이미지 형식을 확인해 주세요");
    }
}
