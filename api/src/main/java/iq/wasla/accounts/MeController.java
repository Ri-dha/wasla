package iq.wasla.accounts;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import iq.wasla.accounts.AuthDtos.ChangeEmailRequest;
import iq.wasla.accounts.AuthDtos.ChangePasswordRequest;
import iq.wasla.accounts.AuthDtos.DeleteAccountRequest;
import iq.wasla.accounts.AuthDtos.DeletePreview;
import iq.wasla.accounts.AuthDtos.LocaleRequest;
import iq.wasla.accounts.AuthDtos.UserView;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The signed-in user's own account. Reads run under row-level security as that user. */
@RestController
class MeController {

    private final UserRepository users;
    private final AccountDocumentService documents;
    private final AccountSettingsService settings;
    private final AccountDeletionService deletion;
    private final RefreshCookie cookies;

    MeController(UserRepository users, AccountDocumentService documents, AccountSettingsService settings,
            AccountDeletionService deletion, RefreshCookie cookies) {
        this.users = users;
        this.documents = documents;
        this.settings = settings;
        this.deletion = deletion;
        this.cookies = cookies;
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

    /** FR-30: the language of the pages and of every email from now on. */
    @PutMapping("/api/v1/me/locale")
    UserView setLocale(@Valid @RequestBody LocaleRequest body) {
        return settings.setLocale(CurrentUser.id(), body.locale());
    }

    /**
     * Needs the current password. Every other session is signed out; this one goes on with the
     * refresh cookie set here.
     */
    @PostMapping("/api/v1/me/password")
    UserView changePassword(@Valid @RequestBody ChangePasswordRequest body, HttpServletResponse response) {
        AccountSettingsService.PasswordChanged changed = settings.changePassword(CurrentUser.id(),
                body.currentPassword(), body.newPassword());
        cookies.set(response, changed.refreshToken());
        return changed.user();
    }

    /**
     * Needs the current password. The new address takes effect when the link mailed to it is used
     * ({@code POST /api/v1/auth/confirm-email-change}); until then it is the answer's {@code pendingEmail}.
     */
    @PostMapping("/api/v1/me/email")
    UserView changeEmail(@Valid @RequestBody ChangeEmailRequest body) {
        return settings.requestEmailChange(CurrentUser.id(), body.email(), body.password());
    }

    /** NFR-06: what deleting the account would close, for the dialog to list before the user confirms. */
    @GetMapping("/api/v1/me/delete-preview")
    DeletePreview deletePreview() {
        return deletion.preview(CurrentUser.id());
    }

    /** NFR-06: empties the account at once, with no way back. 409 {@code active_deals} while a deal is in progress. */
    @PostMapping("/api/v1/me/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@Valid @RequestBody DeleteAccountRequest body, HttpServletResponse response) {
        deletion.delete(CurrentUser.id(), body.password());
        cookies.clear(response);
    }
}
