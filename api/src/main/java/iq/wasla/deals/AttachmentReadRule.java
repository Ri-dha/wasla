package iq.wasla.deals;

import java.util.UUID;

import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileReadRule;
import iq.wasla.files.StoredFile;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** FR-03, FR-23: whoever reads a deal's thread reads the files attached in it. */
@Component
class AttachmentReadRule implements FileReadRule {

    private final MessageRepository messages;

    AttachmentReadRule(MessageRepository messages) {
        this.messages = messages;
    }

    @Override
    public boolean mayRead(StoredFile file, UUID userId) {
        if (file.getPurpose() != FilePurpose.MESSAGE_ATTACHMENT) {
            return false;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return messages.readsAttachment(file.getId(), userId, admin);
    }
}
