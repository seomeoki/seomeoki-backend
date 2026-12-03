package com.seomeoki.file.service;

import com.seomeoki.common.ApiException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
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

    static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE",
                "파일 크기와 이미지 형식을 확인해 주세요");
    }
}
