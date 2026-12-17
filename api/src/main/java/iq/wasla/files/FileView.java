package iq.wasla.files;

import java.util.UUID;

public record FileView(UUID id, String name, String contentType, long size, String url) {

    public static FileView of(StoredFile file) {
        return new FileView(file.getId(), file.getOriginalName(), file.getContentType(), file.getSizeBytes(),
                (file.getPurpose().isPublic() ? "/api/v1/public/files/" : "/api/v1/files/") + file.getId());
    }
}
