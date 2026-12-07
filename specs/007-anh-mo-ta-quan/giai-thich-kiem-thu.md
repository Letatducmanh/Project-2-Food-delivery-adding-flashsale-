# Giải thích kiểm thử của tính năng 007-anh-mo-ta-quan (bản ngắn)

Tài liệu này giúp sinh viên trình bày và bảo vệ phần kiểm thử của 007. Mọi tên lớp, tên phương thức và con số đều lấy từ tệp thật: các lớp test trong `restaurant-service/src/test` và `api-gateway/src/test`, các dòng "Kết quả" trong `tasks.md`, và `ket-qua-smoke.md`. Chỗ nào không có bằng chứng thì ghi "chưa kiểm". Bản đầy đủ về cách làm (Testcontainers, đột biến thủ công) giống 006: xem `specs/006-khach-xem-quan/giai-thich-kiem-thu.md`.

## 1. Số liệu chính

- `.\mvnw test` ngày 2026-12-07: **3011 test, 0 lỗi, 0 bỏ qua**. Gồm `restaurant-service` **2398** (1982 trước 007), `api-gateway` **437** (358 trước 007), `identity-service` **174**, `discovery-server` **2**. PostgreSQL 16 và Redis 8 thật qua Testcontainers.
- **24 lớp test mới**: 21 ở `restaurant-service`, 3 ở `api-gateway` (`RestaurantImageRoutesTest`, `RestaurantImageRouteRateLimitTest`, `RestaurantImageUploadRouteTest`). Sửa **9 chỗ** ở test cũ, chỉ để chấp nhận trường mới (danh sách ở `docs/tien-do-thiet-ke-csdl.md` mục 17.2).
- **9 đột biến bắt buộc, cả 9 làm test đỏ đúng ca** (mục 3).
- Smoke qua Gateway thật (`ket-qua-smoke.md`):

| Script | Chế độ | Kịch bản | Đạt | Không đạt | Không kiểm được |
|--------|--------|----------|-----|-----------|-----------------|
| `smoke-007.ps1` | host | 55 | 51 | 0 | 4 |
| `smoke-007.ps1` | `-Docker` | 56 | 56 | 0 | 0 |
| `smoke-005.ps1` (hồi quy) | host | 353 | 343 | 0 | 10 |
| `smoke-006.ps1` (hồi quy) | host | 226 | 226 | 0 | 0 |

- Đo khi triển khai: **#4 đạt** (thư mục `restaurants/` tự tạo trong volume, chủ `999:999`, quyền `755`); **#5 đạt** (đặt ảnh 5 MiB qua Gateway 0,207 giây ở host, 0,127 giây ở Docker; mục tiêu SC-001 dưới 5 giây).

## 2. Truy vết ngắn

Lớp không ghi gói thuộc `restaurant-service`; `restaurant/` là gói `restaurant`, `publicview/` là gói `publicview`. Tên phương thức chỉ là ví dụ tiêu biểu.

| Mã | Test tiêu biểu | Smoke |
|----|----------------|-------|
| FR-001, FR-002 | `restaurant/RestaurantImageWriteTest`: `replacingAnImageCreatesANewKeyAndRemovesTheOldFile`, `logoAndCoverAreIndependent`, `deletingAnExistingImageClearsTheColumnAndTheFile` | Khối "Chủ quán" |
| FR-003 | `restaurant/RestaurantDescriptionWriteTest`: `crlfBecomesLf`, `controlCharactersAre400AtDescriptionNot500`, `fiveHundredEmojiAreAcceptedAndFiveHundredOneAreNot`, `aBlankDescriptionClearsItAndStoresNull` | Có |
| FR-004, SC-002 | `restaurant/RestaurantImageErrorsTest`: `aDeclaredContentTypeThatContradictsTheContentIs400`, `anImageOfFiveMebibytesPlusOneIs413AtImage`, `twoImagePartsAre400AtImage`; `RestaurantImageWriteTest`: `anImageOfExactlyFiveMebibytesIsAcceptedAndTheTimeIsRecorded` | Ảnh 5 MiB, sai loại |
| FR-005 | `restaurant/RestaurantMediaAtomicityTest` (6 test, mục 4.1) | Kho sau mỗi bước (Docker) |
| FR-006, FR-007 | `restaurant/RestaurantMediaStateMatrixTest`: `eachStatusAndOperation`, `aStaleVersionComesBeforeTheLock`; `RestaurantMediaOwnershipTest`; `ConcurrentRestaurantMediaTest` | Hai tab song song |
| FR-009 | `restaurant/OwnerRestaurantImageServingTest`: `theOwnerSeesBothImagesInEveryStatus`; `RestaurantViewMediaFieldsTest` | Có |
| FR-010, FR-011 | `publicview/PublicRestaurantMediaFieldsTest`: `theNumberOfSqlStatementsStaysAtTheFixedCountsOf006`, `dishSearchAndMenuAreUnchanged`; `PublicRestaurantMediaVisibilityTest` | Quét trường cấm |
| FR-012, SC-003 | `publicview/PublicRestaurantImageTest`: `everyHiddenCaseHasTheSameBodyApartFromTimestampAndTraceId`, `aHiddenRestaurantNeverGets304EvenWithAMatchingEtag` | Quán mẫu thứ 12 `404` |
| FR-013, FR-016, SC-007 | gateway `RestaurantImageRouteRateLimitTest`: `thirtyConsecutiveCallsFromOneAddressNeverGet429`; `RestaurantImageRoutesTest`: `aWriteToThePublicShapeReachesTheServiceWhichAnswers405`; `RestaurantImageUploadRouteTest`: `oneByteOverSixMebibytesIs413` | Có |
| FR-014, SC-005 | `publicview/RestaurantMediaInvalidationTest`: `w18SetLogo` đến `w23ClearDescription`; `RestaurantMediaFreshnessTest`; `RestaurantMediaRedisDownTest` | Đệm sau mỗi ghi |
| FR-015 | `publicview/PublicDetailCacheVersionTest`: `aVersionOneEntryFromTheOldBuildIsReplacedByAVersionTwoEntryFromTheDatabase`; `RestaurantMediaCacheConcurrencyTest` | Khóa `restaurant:detail` là `v` 2 |
| FR-017, SC-008 | (script) | Khối "Dữ liệu mẫu" 5/5 |

## 3. Chín đột biến

Mỗi đột biến: sửa tạm một chỗ, chạy test, test phải đỏ, sửa ngược bằng tay, kiểm `git hash-object` trước bằng sau.

| # | Đột biến | Test đỏ |
|---|----------|---------|
| 1–6 | Bỏ lời gọi `invalidateAfterCommit` ở `setLogo`, `clearLogo`, `setCover`, `clearCover`, `setDescription`, `clearDescription` (`RestaurantMediaWriter`) | Mỗi lần **chỉ đúng một ca**: `w18SetLogo`, `w19ClearLogo`, `w20SetCover`, `w21ClearCover`, `w22SetDescription`, `w23ClearDescription` |
| 7 | `DETAIL_ENVELOPE_VERSION` 2 thành 1 (`PublicCacheKeys`) | 5 trên 13 test (`CacheEnvelopeVersionTest` 2, `PublicDetailCacheVersionTest` 3) |
| 8 | Bỏ `AND r.approval_status = 'APPROVED'` khỏi câu lấy khóa ảnh (`PublicRestaurantQuery`) | 9 trên 40 test của `PublicRestaurantImageTest` (quán ẩn trả `200`/`304` thay vì `404`) |
| 9 | Hai mẫu `{id:[0-9]+}` thành `{id}` (`application-test.yml`) | 22 trên 46 test của `RestaurantImageRoutesTest` |

## 4. Bốn điều khó bảo vệ nhất

**4.1 Ghi tệp rồi mới ghi DB, và dọn tệp.** Tệp mới được ghi vào kho (qua `.part` rồi đổi tên) **trước** giao dịch, vì không nên giữ khóa dòng quán trong lúc ghi 5 MiB. Trong giao dịch, `RestaurantMediaWriter` đăng ký "xóa tệp mới nếu không commit" trước mọi thao tác DB, và "xóa tệp cũ sau commit". Bằng chứng: `RestaurantMediaAtomicityTest`: `aDatabaseFailureAfterTheFileIsStoredRollsBackAndRemovesTheNewFile`, `aFailureWritingTheFileKeepsTheOldImageAndLeavesNoFile`, `aFailureDeletingTheReplacedFileAfterCommitStillSucceedsAndLogsOneWarningWithoutTheKey`. Dọn tệp cũ lỗi thì chỉ ghi log và tệp thành mồ côi (hạn chế đã biết); `clean-test-data.ps1` liệt kê được (smoke: 0 tệp mồ côi, 0 `.part`).

**4.2 `STALE_VERSION` trước `RESTAURANT_LOCKED`, và nhánh "không đổi gì".** Dưới khóa dòng, thứ tự kiểm là `version` (`409 STALE_VERSION`) rồi `PENDING` (`409 RESTAURANT_LOCKED`) rồi "không đổi gì". Hệ quả: quán `PENDING` bị khóa **kể cả** khi thao tác không đổi gì, và "không đổi gì" (xóa ảnh chưa có, gửi đúng mô tả đang có) trả `200` mà không tăng `version`, không xóa đệm. Bằng chứng: `RestaurantMediaStateMatrixTest`: `aStaleVersionComesBeforeTheLock`, `aPendingRestaurantIsLockedEvenWhenDeletingAnAbsentImage`, `aPendingRestaurantIsLockedForANoOpDescription`; `RestaurantDescriptionWriteTest`: `sendingTheSameDescriptionChangesNothing`; `RestaurantMediaInvalidationTest`: `noInvalidationWhenTheDescriptionDoesNotChangeOrIsRejected`.

**4.3 Phong bì đệm `v` theo loại khóa.** Chỉ chi tiết quán đổi hình dạng nên chỉ `restaurant:detail` lên `v` 2; thực đơn và loại hình giữ `v` 1 để không làm hỏng đệm và test của chúng. Bản `v` 1 còn trong Redis bị coi là hỏng, xóa và nạp lại; bản `v` 2 thiếu `hasLogo` hay `hasCover` cũng bị coi là hỏng (việc chưa đo #6, đạt). Bằng chứng: `PublicDetailCacheVersionTest` (7 test, gồm `theMenuEntryStaysVersionOneAndIsNotReplaced`, `aHundredReadsNeverLeaveAVersionOneDetailEntry`) và đột biến 7.

**4.4 Ảnh công khai: mọi trường hợp ẩn cùng một `404`.** Quán không tồn tại, `PENDING`, `REJECTED`, hoặc chưa có ảnh đó đều nhận cùng `404 RESTAURANT_NOT_FOUND` "Không tìm thấy ảnh quán", khác nhau chỉ ở `timestamp` và `traceId`; điều kiện được kiểm **trước** so `ETag` nên quán ẩn không bao giờ nhận `304`. Bằng chứng: `PublicRestaurantImageTest`: `onlyAnApprovedRestaurantWithThatImageIsServed`, `everyHiddenCaseHasTheSameBodyApartFromTimestampAndTraceId`, `aHiddenRestaurantNeverGets304EvenWithAMatchingEtag`, `aNonNumericOrOverflowingIdIsTheSame404`, và đột biến 8.

## 5. Chưa kiểm, hoặc lệch có chủ đích

- **Redis dừng qua Gateway:** `smoke-007.ps1 -WithRedisStop` **không chạy** (sinh viên không cho phép). Ghi khi Redis treo chỉ kiểm ở mức service: `RestaurantMediaRedisDownTest` (2 test).
- **`app.gateway.public-paths` trong `application.yml` thật** chỉ được kiểm bằng smoke: test của Gateway nạp route thật từ `application.yml`, nhưng danh sách `public-paths` bị thay bằng bản sao trong `application-test.yml` (tệp test chép lại cả danh sách). Hai tệp khai cùng hai mẫu, nhưng không có test nào so hai danh sách với nhau; đột biến 9 chỉ sửa bản sao.
- **4 ca "Kho sau …" ở chế độ host không kiểm được**: service chạy trong Docker nên kho nằm trong volume, máy host không đọc được. Lượt `-Docker` kiểm đủ (56/56).
- **Không kiểm kích thước điểm ảnh** (C1 đã chốt, rủi ro đã chấp nhận): ảnh chỉ được kiểm dấu hiệu đầu tệp và dung lượng; tệp có đầu JPEG hay PNG đúng nhưng thân hỏng vẫn được nhận.
- **`ETag` của ảnh công khai là khóa tệp (UUID)**, như ảnh món của 005, không phải băm nội dung. Đổi mỗi lần thay ảnh; gửi lại cùng byte vẫn là ảnh mới với `ETag` mới (`uploadingTheSameBytesAgainIsStillAWrite`).
- **FR-016 và SC-007 lệch spec có chủ đích:** spec đòi "phương thức khác `GET` không được coi là công khai", nhưng `public-paths` của Gateway khớp mọi phương thức. Gateway cho qua mọi phương thức ở hai đường ảnh công khai mà không cần token; phương thức khác rơi xuống route chung (có giới hạn tần suất) và restaurant-service trả `405` (`aWriteToThePublicShapeReachesTheServiceWhichAnswers405`, `PublicRestaurantImageTest.otherMethodsAre405`).
- **Đo #1, #2, #3 lệch plan** (đã xử lý, không còn mở): hai phần `image` được Spring gắn không báo lỗi nên controller tự đếm; quan sát đệm trong giao dịch dùng spy `RestaurantViewMapper`; ký tự thay thế đứng riêng bị từ chối `400` (`aLoneSurrogateIs400AtDescriptionAndChangesNothingNotEvenTheCache`).
