package com.seomeoki.file.service;

import com.seomeoki.common.ApiException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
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
                reader.setInput(input, false, true);
                int frames = reader.getNumImages(true);
                if (frames < 1 || frames > MAX_FRAMES) {
                    throw invalid();
                }
                long total = 0;
                for (int i = 0; i < frames; i++) {
                    long pixels = (long) reader.getWidth(i) * reader.getHeight(i);
                    total += pixels;
                    if (pixels < 1 || pixels > MAX_FRAME_PIXELS || total > MAX_TOTAL_PIXELS) {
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
