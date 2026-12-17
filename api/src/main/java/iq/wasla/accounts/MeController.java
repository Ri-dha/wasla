package iq.wasla.accounts;

import iq.wasla.accounts.AuthDtos.UserView;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The signed-in user's own account. Reads run under row-level security as that user. */
@RestController
class MeController {

    private final UserRepository users;
    private final AccountDocumentService documents;

    MeController(UserRepository users, AccountDocumentService documents) {
        this.users = users;
        this.documents = documents;
    }

    @GetMapping("/api/v1/me")
    UserView me() {
        return users.findById(CurrentUser.id())
                .map(UserView::of)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again"));
    }

    @GetMapping("/api/v1/me/document")
    DocumentView document() {
        return documents.latest(CurrentUser.id()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, "document_not_found", "No document has been sent yet"));
    }

    @PutMapping(path = "/api/v1/me/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    DocumentView replaceDocument(@RequestPart(name = "document", required = false) MultipartFile document) {
        return documents.replace(CurrentUser.id(), document);
    }
}
