package iq.wasla.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.IntegrationTest;
import iq.wasla.accounts.UiLocale;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.storage.ObjectStorage;
import iq.wasla.common.storage.StorageException;
import iq.wasla.common.storage.StorageProperties;
import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import software.amazon.awssdk.services.s3.S3Client;

/** THE-37 R-03, NFR-03, NFR-05: upload and private download of files, end to end against SeaweedFS. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class FileEndpointsIT extends IntegrationTest {

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n"
            .getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    @Autowired
    MockMvc mvc;

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    JwtEncoder jwtEncoder;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    FileService fileService;

    @Autowired
    StoredFileRepository fileRepository;

    @Autowired
    S3Client s3;

    @Autowired
    StorageProperties storageProperties;

    @Test
    void ownerUploadsAndReadsTheFileBack() throws Exception {
        User owner = newUser(UserRole.BRAND);

        MvcResult upload = mvc.perform(upload(owner, "Trade licence.pdf", "application/pdf", PDF, "ACCOUNT_DOCUMENT"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Trade licence.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.size").value(PDF.length))
                .andReturn();
        String id = JsonPath.read(upload.getResponse().getContentAsString(), "$.id");
        String url = JsonPath.read(upload.getResponse().getContentAsString(), "$.url");
        assertThat(url).isEqualTo("/api/v1/files/" + id);
        assertThat(upload.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(url);

        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, PDF.length))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.startsWith("inline; filename=")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, no-store"));

        String key = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select object_key from files where id = ?::uuid and owner_id = ?", String.class, id, owner.getId()));
        assertThat(key).matches("account_document/\\d{4}/[0-9a-f-]{36}");
    }

    @Test
    @DisplayName("NFR-03: another user gets 404, the same answer as for a file that does not exist")
    void anotherUserGetsNotFound() throws Exception {
        String url = uploaded(newUser(UserRole.BRAND), PDF);
        User other = newUser(UserRole.CREATOR);

        for (String path : new String[] {url, "/api/v1/files/" + UUID.randomUUID(), "/api/v1/files/not-a-uuid"}) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("file_not_found"));
        }
    }

    @Test
    void adminReadsAnotherUsersFile() throws Exception {
        String url = uploaded(newUser(UserRole.CREATOR), JPEG);

        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(newUser(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(content().bytes(JPEG))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/jpeg"));
    }

    @Test
    void anonymousIsUnauthorised() throws Exception {
        String url = uploaded(newUser(UserRole.BRAND), PDF);

        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", "a.pdf", "application/pdf", PDF))
                        .param("purpose", "AVATAR"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("THE-13 FR-05: a logo and a profile photo are public images, readable when not signed in")
    void anonymousReadsALogoAndAnAvatar() throws Exception {
        User brand = newUser(UserRole.BRAND);
        for (String purpose : new String[] {"LOGO", "AVATAR"}) {
            MvcResult upload = mvc.perform(upload(brand, "image.png", "image/png", PNG, purpose))
                    .andExpect(status().isCreated()).andReturn();
            String id = JsonPath.read(upload.getResponse().getContentAsString(), "$.id");
            String url = JsonPath.read(upload.getResponse().getContentAsString(), "$.url");
            assertThat(url).isEqualTo("/api/v1/public/files/" + id);

            mvc.perform(get(url))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(PNG))
                    .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=86400, immutable"));
            mvc.perform(get("/api/v1/files/" + id)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("NFR-03: the public URL serves no other purpose: a sign-up document answers 404, even to its owner")
    void publicUrlRefusesEveryOtherPurpose() throws Exception {
        User owner = newUser(UserRole.BRAND);
        String documentId = uploaded(owner, PDF).substring("/api/v1/files/".length());

        for (String path : new String[] {"/api/v1/public/files/" + documentId,
                "/api/v1/public/files/" + UUID.randomUUID(), "/api/v1/public/files/not-a-uuid"}) {
            mvc.perform(get(path))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("file_not_found"));
        }
        mvc.perform(get("/api/v1/public/files/" + documentId).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("THE-13 FR-05: a file is attached only by its owner and only with the expected purpose")
    void requireOwnedFileChecksOwnerAndPurpose() {
        User owner = newUser(UserRole.BRAND);
        User other = newUser(UserRole.BRAND);
        StoredFile logo = fileService.store(owner.getId(), FilePurpose.LOGO,
                new MockMultipartFile("file", "l.png", "image/png", PNG));

        assertThat(fileService.requireOwnedFile(logo.getId(), owner.getId(), FilePurpose.LOGO).getId())
                .isEqualTo(logo.getId());

        assertNotAllowed(logo.getId(), other.getId(), FilePurpose.LOGO);
        assertNotAllowed(logo.getId(), owner.getId(), FilePurpose.AVATAR);
        assertNotAllowed(UUID.randomUUID(), owner.getId(), FilePurpose.LOGO);
        assertNotAllowed(null, owner.getId(), FilePurpose.LOGO);
    }

    private void assertNotAllowed(UUID fileId, UUID ownerId, FilePurpose purpose) {
        assertThatThrownBy(() -> fileService.requireOwnedFile(fileId, ownerId, purpose))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status().value()).isEqualTo(400);
                    assertThat(e.code()).isEqualTo("file_not_allowed");
                });
    }

    @Test
    void typeComesFromTheBytesNotTheNameOrTheClientHeader() throws Exception {
        User user = newUser(UserRole.CREATOR);

        MvcResult png = mvc.perform(upload(user, "scan.pdf", "application/pdf", PNG, "AVATAR"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.name").value("scan.png"))
                .andReturn();
        String url = JsonPath.read(png.getResponse().getContentAsString(), "$.url");
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"));

        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.US_ASCII);
        mvc.perform(upload(user, "photo.png", "image/png", html, "AVATAR"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("file_type_not_allowed"));
    }

    @Test
    void emptyFileMissingFileAndUnknownPurposeAreRejected() throws Exception {
        User user = newUser(UserRole.BRAND);

        mvc.perform(upload(user, "empty.pdf", "application/pdf", new byte[0], "AVATAR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file_empty"));
        mvc.perform(multipart("/api/v1/files").param("purpose", "AVATAR")
                        .header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file_empty"));
        mvc.perform(upload(user, "a.pdf", "application/pdf", PDF, "SOMETHING_ELSE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file_purpose_invalid"));
    }

    @Test
    void fileOverTenMegabytesIsRejected() throws Exception {
        byte[] big = Arrays.copyOf(PDF, (int) FileService.MAX_SIZE_BYTES + 1);

        mvc.perform(upload(newUser(UserRole.BRAND), "big.pdf", "application/pdf", big, "ACCOUNT_DOCUMENT"))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.code").value("file_too_large"));
    }

    @Test
    @DisplayName("over real HTTP the servlet limit answers with a problem detail, not a bare 413")
    void servletLimitAnswersWithAProblemDetail() throws Exception {
        String boundary = "wasla" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\nACCOUNT_DOCUMENT\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        body.write(Arrays.copyOf(PDF, (int) FileService.MAX_SIZE_BYTES + 512 * 1024));
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));

        HttpResponse<String> response = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/files"))
                        .header(HttpHeaders.AUTHORIZATION, bearer(newUser(UserRole.BRAND)))
                        .header(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE)).hasValue("application/problem+json");
        assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("file_too_large");
    }

    @Test
    @DisplayName("NFR-05: uploads are limited to 30 an hour per user")
    void uploadsAreRateLimitedPerUser() throws Exception {
        User user = newUser(UserRole.CREATOR);
        for (int i = 0; i < 30; i++) {
            mvc.perform(upload(user, "a.png", "image/png", PNG, "MESSAGE_ATTACHMENT")).andExpect(status().isCreated());
        }

        mvc.perform(upload(user, "a.png", "image/png", PNG, "MESSAGE_ATTACHMENT"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate_limited"));
        mvc.perform(upload(newUser(UserRole.CREATOR), "a.png", "image/png", PNG, "MESSAGE_ATTACHMENT"))
                .andExpect(status().isCreated());
    }

    @Test
    void objectIsRemovedWhenItsRowCannotBeSaved() {
        UUID nobody = UUID.randomUUID();
        // Other tests leave receipts behind: only this upload must be gone.
        var before = s3.listObjectsV2(b -> b.bucket(storageProperties.bucket()).prefix("payment_receipt/")).contents();

        assertThatThrownBy(() -> fileService.store(nobody, FilePurpose.PAYMENT_RECEIPT,
                new MockMultipartFile("file", "r.pdf", "application/pdf", PDF)))
                .rootCause().hasMessageContaining("files_owner_id_fkey");

        assertThat(s3.listObjectsV2(b -> b.bucket(storageProperties.bucket()).prefix("payment_receipt/")).contents())
                .isEqualTo(before);
    }

    @Test
    void noRowIsSavedWhenTheObjectStoreFails() {
        User owner = newUser(UserRole.BRAND);
        ObjectStorage broken = new ObjectStorage() {
            @Override
            public void put(String key, String contentType, long length, InputStream content) {
                throw new StorageException("down", null);
            }

            @Override
            public Optional<StoredObject> get(String key) {
                return Optional.empty();
            }

            @Override
            public void delete(String key) {
            }
        };
        FileService service = new FileService(fileRepository, broken, tx, Clock.systemUTC(), java.util.List.of());

        assertThatThrownBy(() -> service.store(owner.getId(), FilePurpose.LOGO,
                new MockMultipartFile("file", "l.png", "image/png", PNG)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo("storage_unavailable"));

        Integer rows = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from files where owner_id = ?", Integer.class, owner.getId()));
        assertThat(rows).isZero();
    }

    private String uploaded(User owner, byte[] bytes) throws Exception {
        MvcResult result = mvc.perform(upload(owner, "doc", "application/octet-stream", bytes, "ACCOUNT_DOCUMENT"))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.url");
    }

    private RequestBuilder upload(User user, String name, String clientType, byte[] bytes,
            String purpose) {
        return multipart("/api/v1/files").file(new MockMultipartFile("file", name, clientType, bytes))
                .param("purpose", purpose)
                .header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    private User newUser(UserRole role) {
        return RlsContext.asSystem(tx, () -> users.save(new User("files-" + UUID.randomUUID() + "@example.com",
                "{noop}x", role, "Files " + role, UiLocale.en)));
    }

    private String bearer(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.getId().toString())
                .claim("role", user.getRole().name())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .build();
        return "Bearer " + jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
