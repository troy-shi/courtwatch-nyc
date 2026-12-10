package nyu.cs6103.courtwatch.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.web.ApiException;

/**
 * Stores evidence under server-generated names. The client filename and declared type are never
 * trusted; the media type comes from the file's magic bytes.
 */
@Component
public class EvidenceStorage {

    public static final long MAX_BYTES = 8L * 1024 * 1024;

    public record StagedEvidence(Path path, String storageName, String mediaType, long sizeBytes, String sha256) {
    }

    private final Path root;

    public EvidenceStorage(CourtWatchProperties properties) {
        this.root = Path.of(properties.uploadDir()).toAbsolutePath().normalize();
    }

    public StagedEvidence stage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("A photo of the sheet entry is required.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw ApiException.badRequest("The photo is larger than 8 MB.");
        }
        try {
            byte[] header = new byte[8];
            int read;
            try (InputStream in = file.getInputStream()) {
                read = in.readNBytes(header, 0, header.length);
            }
            String mediaType = detectMediaType(header, read);
            if (mediaType == null) {
                throw ApiException.badRequest("Only JPEG or PNG photos are accepted.");
            }
            String extension = mediaType.equals("image/png") ? ".png" : ".jpg";
            String storageName = UUID.randomUUID() + extension;
            Path target = resolve("original", storageName);
            Files.createDirectories(target.getParent());

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(file.getInputStream(), digest)) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return new StagedEvidence(target, storageName, mediaType, Files.size(target),
                    HexFormat.of().formatHex(digest.digest()));
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not store evidence", exception);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The file was written before the transaction; remove it if the transaction rolls back. */
    public void deleteOnRollback(StagedEvidence staged) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    deleteQuietly(staged.path());
                }
            }
        });
    }

    public void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // A leftover orphan file is harmless and never served.
        }
    }

    /** Resolves a stored name inside the evidence root and refuses anything that escapes it. */
    public Path resolve(String folder, String storageName) {
        if (storageName == null || !storageName.matches("[A-Za-z0-9-]+(_thumb)?\\.(png|jpg)")) {
            throw ApiException.badRequest("Invalid evidence name.");
        }
        Path path = root.resolve(folder).resolve(storageName).normalize();
        if (!path.startsWith(root)) {
            throw ApiException.badRequest("Invalid evidence name.");
        }
        return path;
    }

    static String detectMediaType(byte[] header, int length) {
        if (length >= 3 && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (length >= 8 && (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G'
                && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A) {
            return "image/png";
        }
        return null;
    }
}
