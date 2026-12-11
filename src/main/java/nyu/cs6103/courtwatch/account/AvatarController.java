package nyu.cs6103.courtwatch.account;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import nyu.cs6103.courtwatch.evidence.EvidenceStorage;

/**
 * Profile pictures are public, like display names, and so are venue cover pictures. Each upload gets a new name,
 * so they cache well.
 */
@RestController
public class AvatarController {

    private final EvidenceStorage storage;

    public AvatarController(EvidenceStorage storage) {
        this.storage = storage;
    }

    @GetMapping("/api/public/avatars/{name}")
    public ResponseEntity<FileSystemResource> avatar(@PathVariable String name) {
        Path file = storage.resolve(AccountService.AVATARS, name);
        if (!name.endsWith(".png") || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                .body(new FileSystemResource(file));
    }

    public static final String COVERS = "covers";

    @GetMapping("/api/public/covers/{name}")
    public ResponseEntity<FileSystemResource> cover(@PathVariable String name) {
        Path file = storage.resolve(COVERS, name);
        if (!name.endsWith(".jpg") || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                .body(new FileSystemResource(file));
    }
}
