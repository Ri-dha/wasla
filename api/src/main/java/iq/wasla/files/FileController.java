package iq.wasla.files;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.files.FileService.Download;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
class FileController {

    private static final int UPLOADS_PER_HOUR = 30;

    private final FileService files;
    private final RateLimiter rateLimiter;

    FileController(FileService files, RateLimiter rateLimiter) {
        this.files = files;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping(path = "/api/v1/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<FileView> upload(@RequestPart(name = "file", required = false) MultipartFile file,
            @RequestParam(name = "purpose", required = false) String purpose) {
        UUID userId = CurrentUser.id();
        rateLimiter.check("file-upload:" + userId, UPLOADS_PER_HOUR, Duration.ofHours(1));
        FileView view = FileView.of(files.store(userId, parsePurpose(purpose), file));
        return ResponseEntity.created(URI.create(view.url())).body(view);
    }

    // 404 for a file that exists but is not the caller's, so ids cannot be probed.
    @GetMapping("/api/v1/files/{id}")
    ResponseEntity<InputStreamResource> download(@PathVariable String id) {
        return respond(parseId(id).flatMap(files::open), "private, no-store");
    }

    @GetMapping("/api/v1/public/files/{id}")
    ResponseEntity<InputStreamResource> publicDownload(@PathVariable String id) {
        return respond(parseId(id).flatMap(files::openPublic), "public, max-age=86400, immutable");
    }

    private static ResponseEntity<InputStreamResource> respond(Optional<Download> found, String cacheControl) {
        Download download = found.orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, "file_not_found", "File not found"));
        StoredFile file = download.file();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.getContentType()))
                .contentLength(download.object().length())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                .body(new InputStreamResource(download.object().content()));
    }

    private static FilePurpose parsePurpose(String purpose) {
        try {
            return FilePurpose.valueOf(purpose == null ? "" : purpose.strip());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "file_purpose_invalid", "Unknown file purpose");
        }
    }

    private static Optional<UUID> parseId(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
