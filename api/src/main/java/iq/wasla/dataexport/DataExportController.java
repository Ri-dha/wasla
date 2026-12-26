package iq.wasla.dataexport;

import iq.wasla.common.security.CurrentUser;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** NFR-06: the signed-in user's own data as a JSON file, built on request. Three an hour. */
@RestController
class DataExportController {

    static final String FILE_NAME = "wasla-my-data.json";

    private final DataExportService service;

    DataExportController(DataExportService service) {
        this.service = service;
    }

    @GetMapping(path = "/api/v1/me/export", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<byte[]> export() {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(FILE_NAME).build().toString())
                .cacheControl(CacheControl.noStore())
                .body(service.export(CurrentUser.id()));
    }
}
