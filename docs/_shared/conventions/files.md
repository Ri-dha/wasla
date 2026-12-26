---
description: How uploaded files are stored, checked and served
---
# Files

- Objects live in SeaweedFS through the S3 API (`iq.wasla.common.storage.ObjectStorage`), in one
  private bucket (`WASLA_S3_BUCKET`). Dev and test create the bucket; other profiles refuse to
  start without it.
- Every object has a row in `files` (owner, purpose, object key, content type, size) under
  row-level security: the owner and admins read, only system code writes.
- Upload with `POST /api/v1/files` (multipart `file` and `purpose`): 10 MB, PDF, JPEG or PNG decided
  from the file's first bytes, never its name; 30 an hour per user. Server code that already has
  the owner calls `FileService.store(ownerId, purpose, file)`.
- Read with `GET /api/v1/files/{id}`: the owner or an admin; everyone else gets 404.
- Logos and profile photos (purpose `LOGO` or `AVATAR`) are public images: their `url` is
  `/api/v1/public/files/{id}`, served to anyone. Every other purpose stays private.
- A feature that attaches a file takes its id and checks it with
  `FileService.requireOwnedFile(fileId, ownerId, purpose)`.
- The object is written before its row; if the row or the surrounding transaction fails, the
  object is deleted.
- A private file may be readable by more than its owner through a `FileReadRule`: a deliverable
  screenshot is read by whoever reads its deal, for as long as a deliverable holds it; a
  receipt likewise through its payment; a message attachment by whoever may read its thread. A purpose
  may also narrow the allowed types (`DELIVERABLE_SCREENSHOT` takes JPG and PNG only).

Source: `api/src/main/java/iq/wasla/{files,common/storage}/`, `V004__files.sql`.
