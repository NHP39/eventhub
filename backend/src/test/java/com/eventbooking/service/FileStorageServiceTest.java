package com.eventbooking.service;

import com.cloudinary.Uploader;
import com.eventbooking.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FileStorageServiceTest {
    @TempDir Path dir;

    private MockMultipartFile image() throws IOException {
        var data = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", data);
        return new MockMultipartFile("file", "a.html", "text/html", data.toByteArray());
    }

    @Test void localUsesDecodedFormat() throws Exception {
        var service = new FileStorageService(dir, null);
        var url = service.store(image(), "avatars");
        assertTrue(url.endsWith(".png"));
        assertTrue(Files.exists(dir.resolve(url.substring("/uploads/".length()))));
        assertThrows(BadRequestException.class, () -> service.store(image(), "../"));
        assertThrows(BadRequestException.class, () -> service.store(
                new MockMultipartFile("file", "a.jpg", "image/jpeg", "<html>".getBytes()), "events"));
    }

    @Test void cloudNeverFallsBackToDisk() throws Exception {
        var client = mock(Uploader.class);
        var service = new FileStorageService(dir, client);
        String url = "https://res.cloudinary.com/example/image/upload/a.png";
        when(client.upload(any(byte[].class), anyMap()))
                .thenReturn(Map.of("secure_url", url)).thenThrow(new IOException());
        assertEquals(url, service.store(image(), "events"));
        verify(client).upload(any(byte[].class), argThat(opts -> "eventhub".equals(opts.get("folder"))));
        assertThrows(FileStorageService.StorageException.class, () -> service.store(image(), "events"));
        assertFalse(Files.exists(dir.resolve("events")));
    }

    @Test void configChecks() {
        assertThrows(IllegalStateException.class, () -> new FileStorageService(".", "cloudinary", "", "", ""));
        assertThrows(IllegalStateException.class, () -> new FileStorageService(".", "auto", "x", "", ""));
        assertDoesNotThrow(() -> new FileStorageService(".", "auto", "demo", "123", "secret"));
    }
}
