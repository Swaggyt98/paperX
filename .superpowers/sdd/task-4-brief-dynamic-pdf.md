### Task 4: Authenticated single-range PDF streaming

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/HttpByteRange.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperRangeNotSatisfiableException.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperDetailController.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- Create: `main/backend/src/test/java/com/paperx/paper/HttpByteRangeTest.java`
- Modify: `main/backend/src/test/java/com/paperx/paper/PaperApiTest.java`

**Interfaces:**
- Produces: `HttpByteRange.parse(header,size)`, `PaperObjectStorage.openRange(objectKey,offset,length)` and 200/206/416 HTTP behavior。

- [ ] **Step 1: Write pure range parser tests**

Cover these exact cases for a 100-byte object:

```java
assertThat(HttpByteRange.parse("bytes=10-19", 100)).isEqualTo(new HttpByteRange(10, 19));
assertThat(HttpByteRange.parse("bytes=90-", 100)).isEqualTo(new HttpByteRange(90, 99));
assertThat(HttpByteRange.parse("bytes=-10", 100)).isEqualTo(new HttpByteRange(90, 99));
assertThatThrownBy(() -> HttpByteRange.parse("bytes=100-110", 100))
        .isInstanceOf(PaperRangeNotSatisfiableException.class);
assertThatThrownBy(() -> HttpByteRange.parse("bytes=0-1,4-5", 100))
        .isInstanceOf(PaperRangeNotSatisfiableException.class);
```

Also reject missing numbers, negative syntax, end-before-start, zero suffix, non-`bytes` unit and size `<= 0`.

- [ ] **Step 2: Run parser tests and verify class absence**

Run `mvn '-Dtest=HttpByteRangeTest' test`.

Expected: compilation FAIL because the range value object does not exist.

- [ ] **Step 3: Implement the minimal range value object**

The public record exposes this complete parser:

```java
public record HttpByteRange(long start, long end) {
    private static final Pattern SINGLE_RANGE = Pattern.compile("^bytes=(\\d*)-(\\d*)$");

    long length() { return end - start + 1; }

    static HttpByteRange parse(String header, long size) {
        if (size <= 0 || header == null || header.contains(",")) {
            throw new PaperRangeNotSatisfiableException(size);
        }
        Matcher matcher = SINGLE_RANGE.matcher(header.trim());
        if (!matcher.matches() || (matcher.group(1).isEmpty() && matcher.group(2).isEmpty())) {
            throw new PaperRangeNotSatisfiableException(size);
        }
        try {
            if (matcher.group(1).isEmpty()) {
                long suffixLength = Long.parseLong(matcher.group(2));
                if (suffixLength <= 0) throw new PaperRangeNotSatisfiableException(size);
                return new HttpByteRange(Math.max(0, size - suffixLength), size - 1);
            }
            long start = Long.parseLong(matcher.group(1));
            long requestedEnd = matcher.group(2).isEmpty()
                    ? size - 1
                    : Long.parseLong(matcher.group(2));
            if (start >= size || requestedEnd < start) {
                throw new PaperRangeNotSatisfiableException(size);
            }
            return new HttpByteRange(start, Math.min(requestedEnd, size - 1));
        } catch (NumberFormatException exception) {
            throw new PaperRangeNotSatisfiableException(size);
        }
    }
}
```

`PaperRangeNotSatisfiableException` stores `long fileSize()` so the exception handler can emit `Content-Range: bytes */<size>` without querying storage again.

- [ ] **Step 4: Write failing MVC tests for full and partial responses**

Assert full requests return `200`, `Accept-Ranges: bytes`, `Content-Length`, inline filename and bytes. Assert all three valid Range forms return `206`, correct `Content-Range`, exact body bytes, and call:

```java
verify(paperObjectStorage).openRange(objectKey, expectedStart, expectedLength);
```

Assert invalid/multiple ranges return `416` with `Content-Range: bytes */14`. Retain 403 and 404 tests so authorization happens before storage access.

- [ ] **Step 5: Add offset/length MinIO reads**

Extend the interface:

```java
InputStream openRange(String objectKey, long offset, long length);
```

Use MinIO's request builder without buffering the entire object:

```java
return minioClient.getObject(GetObjectArgs.builder()
        .bucket(bucket)
        .object(objectKey)
        .offset(offset)
        .length(length)
        .build());
```

- [ ] **Step 6: Implement authorized 200/206 responses**

Accept `@RequestHeader(value = HttpHeaders.RANGE, required = false) String range`. `PaperService` must load `FileAccess`, verify owner, parse only after authorization, then open either the full stream or exact range. Return an `OpenPaperFile` containing nullable `HttpByteRange range`.

Controller headers:

```java
headers.setAcceptRanges(List.of("bytes"));
headers.setContentLength(file.responseLength());
if (file.range() != null) {
    headers.set(HttpHeaders.CONTENT_RANGE,
            "bytes %d-%d/%d".formatted(file.range().start(), file.range().end(), file.fileSize()));
}
return new ResponseEntity<>(new InputStreamResource(file.stream()), headers,
        file.range() == null ? HttpStatus.OK : HttpStatus.PARTIAL_CONTENT);
```

- [ ] **Step 7: Map 416 and run Backend streaming tests**

Exception handler returns an empty body, status 416, `Accept-Ranges: bytes`, and `Content-Range: bytes */size`.

Run `mvn '-Dtest=HttpByteRangeTest,PaperApiTest' test`.

Expected: PASS.

- [ ] **Step 8: Commit**

```powershell
git add main/backend/src/main/java/com/paperx/paper main/backend/src/main/java/com/paperx/common main/backend/src/test/java/com/paperx/paper
git commit -m "feat(paper): stream authenticated PDF byte ranges"
```

---

