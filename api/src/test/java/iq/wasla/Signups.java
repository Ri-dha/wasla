package iq.wasla;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import java.nio.charset.StandardCharsets;

import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** Builds the multipart sign-up request (FR-01, FR-02): the JSON part "account" and the file part "document". */
public final class Signups {

    public static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n"
            .getBytes(StandardCharsets.US_ASCII);

    private Signups() {
    }

    public static MockMultipartHttpServletRequestBuilder signup(String accountJson) {
        return withoutDocument(accountJson).file(document());
    }

    public static MockMultipartHttpServletRequestBuilder withoutDocument(String accountJson) {
        return multipart("/api/v1/auth/signup").file(new MockMultipartFile("account", "", "application/json",
                accountJson.getBytes(StandardCharsets.UTF_8)));
    }

    public static MockMultipartFile document() {
        return new MockMultipartFile("document", "document.pdf", "application/pdf", PDF);
    }
}
