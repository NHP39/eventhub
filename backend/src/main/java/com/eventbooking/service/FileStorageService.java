package com.eventbooking.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.eventbooking.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static java.nio.file.StandardOpenOption.CREATE_NEW;

@Service
@Slf4j
public class FileStorageService {
    private final Path root;
    private final Uploader uploader;

    @Autowired
    public FileStorageService(@Value("${app.upload.dir:uploads}") String dir,
                              @Value("${IMAGE_STORAGE:auto}") String storage,
                              @Value("${CLOUDINARY_CLOUD_NAME:}") String name,
                              @Value("${CLOUDINARY_API_KEY:}") String key,
                              @Value("${CLOUDINARY_API_SECRET:}") String secret) {
        this(Path.of(dir), configure(storage, name, key, secret));
    }

    FileStorageService(Path root, Uploader uploader) {
        this.root = root;
        this.uploader = uploader;
        log.info("Image storage: {}", uploader == null ? "local" : "Cloudinary");
    }

    private static Uploader configure(String storage, String name, String key, String secret) {
        if ("local".equals(storage)) return null;
        if ("auto".equals(storage) && name.isBlank() && key.isBlank() && secret.isBlank()) return null;
        if (!Set.of("auto", "cloudinary").contains(storage))
            throw new IllegalStateException("IMAGE_STORAGE must be local, cloudinary or auto");
        if (name.isBlank() || key.isBlank() || secret.isBlank())
            throw new IllegalStateException("Missing Cloudinary cloud name, API key or API secret");
        return new Cloudinary(Map.of("cloud_name", name, "api_key", key,
                "api_secret", secret, "secure", true)).uploader();
    }

    public String store(MultipartFile file, String folder) {
        if (!Set.of("avatars", "events", "venues").contains(folder))
            throw new BadRequestException("Thư mục ảnh không hợp lệ");
        if (file == null || file.isEmpty() || file.getSize() > 10L * 1024 * 1024)
            throw new BadRequestException("Ảnh phải có dữ liệu và không vượt quá 10 MB");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("Không đọc được tệp ảnh");
        }
        String format = validate(bytes);
        String id = UUID.randomUUID().toString();
        try {
            if (uploader != null) {
                var result = uploader.upload(bytes, Map.of("resource_type", "image",
                        "folder", "eventhub", "public_id", folder + "-" + id, "overwrite", false,
                        "timeout", 30000));
                if (result.get("secure_url") instanceof String url && url.startsWith("https://"))
                    return url;
                throw new IOException("Missing secure_url");
            }
            Path directory = Files.createDirectories(root.resolve(folder));
            String filename = id + "." + format;
            Files.write(directory.resolve(filename), bytes, CREATE_NEW);
            return "/uploads/" + folder + "/" + filename;
        } catch (IOException | RuntimeException ex) {
            log.warn("Image storage failed: {}", ex.getClass().getSimpleName());
            throw new StorageException();
        }
    }

    public static class StorageException extends RuntimeException {}

    private static String validate(byte[] bytes) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException();
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!Set.of("jpeg", "png", "webp", "gif").contains(format)) throw new IOException();
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width > 10000 || height > 10000 || (long) width * height > 20000000)
                    throw new BadRequestException("Ảnh vượt quá 20 megapixel hoặc 10.000 px mỗi chiều");
                reader.read(0);
                return format.equals("jpeg") ? "jpg" : format;
            } finally {
                reader.dispose();
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BadRequestException("Vui lòng chọn ảnh JPEG, PNG, WebP hoặc GIF hợp lệ");
        }
    }
}
