package iq.wasla.files;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.storage.ObjectStorage;
import iq.wasla.common.storage.ObjectStorage.StoredObject;
import iq.wasla.common.storage.StorageException;
import iq.wasla.common.web.ApiException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileService {

    public static final long MAX_SIZE_BYTES = 10L * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(FileService.class);

    private final StoredFileRepository files;
    private final ObjectStorage storage;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final List<FileReadRule> readRules;

    FileService(StoredFileRepository files, ObjectStorage storage, TransactionTemplate tx, Clock clock,
            List<FileReadRule> readRules) {
        this.readRules = readRules;
        this.files = files;
        this.storage = storage;
        this.tx = tx;
        this.clock = clock;
    }

    public record Download(StoredFile file, StoredObject object) {
    }

    /**
     * Stores an upload for {@code ownerId}; the caller has already established who that is. The
     * object is written first and removed again if its row is not committed, so neither is left
     * without the other.
     */
    public StoredFile store(UUID ownerId, FilePurpose purpose, MultipartFile upload) {
        if (upload == null || upload.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "file_empty", "Choose a file that is not empty");
        }
        if (upload.getSize() > MAX_SIZE_BYTES) {
            throw tooLarge();
        }
        FileType type = sniff(upload);
        if (purpose.imagesOnly() && !type.isImage()) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "file_type_not_allowed",
                    "Only JPEG and PNG files are accepted here");
        }
        String key = purpose.name().toLowerCase(Locale.ROOT) + "/" + Year.now(clock) + "/" + UUID.randomUUID();
        StoredFile file = new StoredFile(ownerId, purpose, key,
                FileNames.sanitise(upload.getOriginalFilename(), type), type.contentType(), upload.getSize());

        try (InputStream in = upload.getInputStream()) {
            storage.put(key, type.contentType(), upload.getSize(), in);
        } catch (IOException | StorageException e) {
            log.error("Could not store upload {}", key, e);
            discard(key);
            throw unavailable();
        }
        try {
            return RlsContext.asSystem(tx, () -> {
                // Covers a caller's own transaction rolling back after this method has returned.
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            discard(key);
                        }
                    }
                });
                return files.saveAndFlush(file);
            });
        } catch (RuntimeException e) {
            discard(key);
            throw e;
        }
    }

    /**
     * The file and its bytes if the signed-in user owns it, is an admin, or a {@link FileReadRule}
     * opens it to them; empty otherwise.
     */
    public Optional<Download> open(UUID id) {
        return files.findById(id).filter(this::mayRead).flatMap(this::download);
    }

    /** What the signed-in user reads of these files, by id; a file they may not read is left out. */
    public Map<UUID, FileView> views(Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : files.findAllById(ids).stream().filter(this::mayRead)
                .collect(Collectors.toMap(StoredFile::getId, FileView::of));
    }

    /** A logo or profile photo, for anyone. The table's policy stays owner-or-admin, so the row is read as system. */
    public Optional<Download> openPublic(UUID id) {
        return RlsContext.asSystem(tx, () -> files.findByIdAndPurposeIn(id, FilePurpose.PUBLIC))
                .flatMap(this::download);
    }

    /** The file a feature is about to attach: it must belong to {@code ownerId} and have {@code purpose}. */
    public StoredFile requireOwnedFile(UUID fileId, UUID ownerId, FilePurpose purpose) {
        Optional<StoredFile> file = fileId == null ? Optional.empty()
                : RlsContext.asSystem(tx, () -> files.findById(fileId));
        return file.filter(f -> f.getOwnerId().equals(ownerId) && f.getPurpose() == purpose)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "file_not_allowed",
                        "This file cannot be used here"));
    }

    private Optional<Download> download(StoredFile file) {
        Optional<StoredObject> object;
        try {
            object = storage.get(file.getObjectKey());
        } catch (StorageException e) {
            log.error("Could not read object {}", file.getObjectKey(), e);
            throw unavailable();
        }
        if (object.isEmpty()) {
            log.error("File {} has no object {}", file.getId(), file.getObjectKey());
        }
        return object.map(o -> new Download(file, o));
    }

    public static ApiException tooLarge() {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "file_too_large", "The file is larger than 10 MB");
    }

    // Row-level security already hides other users' rows; this is the same rule checked again in code.
    private boolean mayRead(StoredFile file) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = auth != null
                && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        Optional<UUID> user = CurrentUser.find();
        return (admin && file.getPurpose().openToAdmins()) || user.filter(file.getOwnerId()::equals).isPresent()
                || user.filter(id -> readRules.stream().anyMatch(rule -> rule.mayRead(file, id))).isPresent();
    }

    private static FileType sniff(MultipartFile upload) {
        byte[] head;
        try (InputStream in = upload.getInputStream()) {
            head = in.readNBytes(FileType.HEAD_LENGTH);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "file_empty", "The file could not be read");
        }
        return FileType.sniff(head).orElseThrow(() -> new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "file_type_not_allowed", "Only PDF, JPEG and PNG files are accepted"));
    }

    private void discard(String key) {
        try {
            storage.delete(key);
        } catch (StorageException e) {
            log.error("Orphaned object {}: its row was not saved and it could not be deleted", key, e);
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "storage_unavailable",
                "File storage is not available, try again later");
    }
}
