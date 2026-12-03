package com.seomeoki.file.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.seomeoki.common.ApiException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageContentTest {
    @Test
    void acceptsDecodableStaticImages() throws Exception {
        for (String extension : new String[] {"png", "jpg", "gif"}) {
            var data = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), extension, data);
            ImageContent.validate(data.toByteArray(), extension);
        }
    }

    @Test
    void countsGifCanvasEvenWhenTheFrameIsSmaller() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "gif", out);
        byte[] gif = out.toByteArray();
        gif[6] = 4;
        gif[8] = 4;
        ImageContent.validate(gif, "gif", 16, 16);
        assertThatThrownBy(() -> ImageContent.validate(gif, "gif", 9, 16)).isInstanceOf(ApiException.class);
    }

    @Test
    void acceptsOnePixelWebp() {
        byte[] webp = Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
        ImageContent.validate(webp, "webp");
    }

    @Test
    void rejectsAnimatedPng() {
        byte[] image = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAACGFjVEwAAAACAAAAAPONk3AAAAAaZmNUTAAAAAAAAAABAAAAAQAAAAAAAAAAAAEACgAAWn8w0AAAAA1JREFUeJxj+J9i9B8ABpAClY4AdBIAAAAaZmNUTAAAAAEAAAABAAAAAQAAAAAAAAAAAAEACgAAwQzaBAAAABFmZEFUAAAAAnicY/ifYvQfAAaQApWdDNprAAAAAElFTkSuQmCC");
        assertThatThrownBy(() -> ImageContent.validate(image, "png")).isInstanceOf(ApiException.class);
    }
}
