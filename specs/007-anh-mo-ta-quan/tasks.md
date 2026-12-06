---

description: "Danh sách task cho tính năng 007-anh-mo-ta-quan"
---

# Tasks: Ảnh quán và mô tả quán

**Input**: Tài liệu thiết kế trong `specs/007-anh-mo-ta-quan/`

**Prerequisites**: plan.md (đã duyệt: D62–D79; điều chỉnh của sinh viên ở "Điều chỉnh sau duyệt" dưới đây), spec.md (đã làm rõ C1–C4), research.md, data-model.md, contracts/merchant-media-api.md, contracts/public-image-api.md, contracts/public-api-delta.md, contracts/gateway-delta.md, quickstart.md

**Tests**: Có. Trong mỗi Phase, task test đứng **trước** task cài đặt (viết test, thấy đỏ, rồi cài đặt cho xanh). Kiểm đột biến làm cuối mỗi Phase theo bảng "Kế hoạch kiểm đột biến" của plan (chỉ 9 đột biến nhóm "Bắt buộc").

**Organization**: Thứ tự Phase theo mục "Thứ tự Phase đề xuất cho tasks" của plan: (1) Nền: ánh xạ, kho ảnh, chuẩn hóa mô tả, test phụ trợ; (2) Trường mới ở phản hồi và Gateway; (3) **US1** ảnh của chủ quán và đường ảnh công khai, cùng W18–W21; (4) **US2** mô tả, cùng W22–W23; (5) **US3** và **US4** kiểm phản hồi công khai, đệm, Redis dừng; (6) script và smoke; (7) tài liệu; (8) hai việc tách riêng bỏ được (hội tụ một vòng, giải thích kiểm thử). **Điểm dừng cho sinh viên duyệt: đúng hai chỗ**: cuối Phase 1 (T014) và cuối cùng (T107). Các Phase khác chỉ "chốt" (ghi kết quả, không chờ duyệt).

## Điều chỉnh sau duyệt (sinh viên, ghi lại để không hỏi lại)

- D63, D64, D65, D67, D68, D69, D72, D74, D75, D77: duyệt đúng như plan.
- D78: chỉ làm **9 đột biến nhóm "Bắt buộc"** (W18–W23, `v` của đệm chi tiết, điều kiện `APPROVED` của ảnh công khai, mẫu `{id:[0-9]+}`); **không** làm 4 đột biến nhóm "Đề xuất thêm".
- D79: **không đổi số** 007 thành 008 hay 008 thành 009. Chỗ nào đang gọi giao diện khách là "007" hoặc giao diện chủ quán, Admin là "008" thì sửa thành cách gọi không số ("giao diện khách", "giao diện chủ quán và Admin"); số hiệu do Spec Kit đặt khi tạo từng tính năng. Phần còn lại của D79 giữ nguyên. (Plan.md còn chữ "đổi số" ở D79, mục "Việc tài liệu" số 3 và "Điểm cần xem lại" số 6: **task T101 sửa các chỗ đó cho khớp**.)
- Điểm cần xem lại: số 1 giữ P2 không đổi (không thêm cờ logo vào tìm món); số 2 giữ D74 (chỉ nhóm `Cc`); số 3 và số 4 gộp thành task T002; số 5 đúng như plan; số 6 theo D79 ở trên; số 7 giữ D65 (`description` vắng hoặc `null` là `400`); số 8 chấp nhận; số 9 đo khi triển khai (mục "Việc chưa đo" dưới đây).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: chạy song song được (khác tệp, không phụ thuộc task chưa xong trong cùng Phase)
- **[Story]**: US1 đến US4 theo spec.md (US1 ảnh của chủ quán, US2 mô tả, US3 khách thấy ảnh và mô tả, US4 đệm tươi). Phase 1, 2, 6, 7, 8 không mang nhãn story. Các test W18–W23 và đệm nằm ở Phase 3 và 4 nhưng mang nhãn `[US4]`.
- Đường dẫn tính từ gốc kho mã `Source code/`. Gói Java: `vn.giaodoan.restaurant` (đường dẫn `restaurant-service/src/main/java/vn/giaodoan/restaurant/...` rút gọn là `<main>/`, và `restaurant-service/src/test/java/vn/giaodoan/restaurant/...` rút gọn là `<test>/`).

## Quy ước dùng trong task

- **Không migration mới** (không `V4`); không sửa `database/restaurant-service/V1__init_schema.sql`, `V2__seed_cuisine_types.sql`, `V3__menu_categories_ci_and_dish_submission.sql`. **Không thư viện mới**: không sửa `pom.xml` nào, không sửa `docs/phien-ban-cong-nghe.md`. **Không** ghi sự kiện outbox, không HTTP client, không giao diện, không mã lỗi mới, không đổi `RoleInterceptor`, `WebConfig`, `ErrorCode`, `role-rules` của Gateway.
- **Không làm**: giờ mở cửa, giấy tờ, kiểm kích thước điểm ảnh (C1), thêm cờ logo vào tìm món (P2), đột biến nhóm "Đề xuất thêm", Admin duyệt lại khi đổi ảnh hoặc mô tả, đổi số hiệu tính năng ở tài liệu.
- Mã và tên bằng tiếng Anh; thông điệp lỗi tiếng Việt, **nguyên văn** theo [contracts/merchant-media-api.md](contracts/merchant-media-api.md) và [contracts/public-image-api.md](contracts/public-image-api.md): "Thiếu ảnh", "Ảnh không được rỗng", "Ảnh phải là JPEG hoặc PNG", "Ảnh vượt quá 5 MiB", "Thiếu số phiên bản hoặc không hợp lệ", "Mô tả không được chứa ký tự điều khiển (kể cả tab)", "Mô tả tối đa 500 ký tự", "Thiếu mô tả; gửi chuỗi rỗng để xóa", "Không tìm thấy ảnh quán", "Bạn chưa nộp hồ sơ nhà hàng", "Quán chưa có logo", "Quán chưa có ảnh bìa", "Không đọc được ảnh quán".
- Log không chứa nội dung ảnh, tên tệp gốc, **khóa tệp**, nội dung mô tả hay thân yêu cầu. Khóa tệp, đường dẫn kho và URL ảnh không bao giờ xuất hiện trong phản hồi hay thông điệp lỗi.
- **Test hiện có không được sửa**, trừ sáu chỗ đã duyệt ở D77 (E1–E6, task T019 đến T024: mỗi chỗ chỉ thêm trường mới vào danh sách đã ghim hoặc đổi phiên bản kỳ vọng của phong bì chi tiết quán, không đổi ý nghĩa kiểm tra) và các tệp **hỗ trợ** test: `<test>/support/RestaurantFixtures.java`, `<test>/support/StoreState.java`, `api-gateway/src/test/java/vn/giaodoan/gateway/mockservice/MockDownstreamController.java`, `api-gateway/src/test/resources/application-test.yml` (chỉ **thêm**). Test mới của 007 (kể cả mở rộng lớp test do chính 007 tạo ở Phase trước) được sửa tự do. Cần sửa test cũ khác thì **dừng và hỏi** (đây là điều kiện bất thường, không phải điểm dừng duyệt).
- Chạy `mvnw` cần Docker Desktop đang chạy (Testcontainers `postgres:16`, `redis:8`); `-Duser.timezone=UTC` đã có trong surefire. Lệnh: `.\mvnw -pl restaurant-service test`, `.\mvnw -pl api-gateway test`, toàn bộ: `.\mvnw test` tại gốc.
- **"Đỏ" của test viết trước gồm cả lỗi biên dịch**. Test và mã của một nhóm phải xong trong cùng một lượt làm việc rồi mới chạy lệnh `-Dtest`.
- **Mốc không hồi quy** (sau 006, 2026-12-04): `restaurant-service` 1982, `api-gateway` 358, `identity-service` 174, `discovery-server` 2 (tổng 2516, 0 lỗi). Không số nào được giảm.
- **Kiểm đột biến** (chỉ 9 đột biến bắt buộc ở các task đánh dấu **ĐỘT BIẾN**): sửa tạm đúng một chỗ, chạy test nêu, test **phải đỏ**, hoàn nguyên bằng cách sửa ngược (không dùng `git checkout`, `git restore`, vì mã 007 chưa commit sẽ mất), chạy lại cho xanh, ghi vào dòng "Kết quả" ngay dưới task. **Trước** khi sửa chạy `git hash-object <tệp>` cho từng tệp sẽ bị đột biến; sau hoàn nguyên chạy lại, hai mã phải bằng nhau (đúng cả với tệp mới chưa được Git theo dõi); ghi **ba mã** vào dòng "Kết quả": trước, đang đột biến, sau hoàn nguyên. Đột biến không làm test đỏ thì **bổ sung test** rồi kiểm lại, không bỏ qua. Không chạy song song hai đột biến. Mẫu dòng Kết quả: `Kết quả (ngày): **đỏ** (<lớp test> <n> test, <m> trượt: <tên test>); đột biến: <mô tả>. Hoàn nguyên rồi chạy lại: <n> test, 0 lỗi. git hash-object <tệp>: trước <mã>, đang đột biến <mã>, sau hoàn nguyên <mã>.`
- **Lớp test có ngữ cảnh Spring riêng** (`@TestConfiguration` riêng, `@MockitoSpyBean`, `@DynamicPropertySource` đổi cấu hình) phải có `@DirtiesContext(classMode = AFTER_CLASS)` (PostgreSQL của Testcontainers hết chỗ nếu nhiều pool, bài học Phase 5 của 006).
- **Redis dừng trong test** dùng `RedisTestSupport.pause()` và `unpause()` (mẫu D60 của 006), **không** dừng Redis dev. `RestaurantIntegrationTest.cleanData` đã `FLUSHALL` và dọn kho đệ quy, nên tệp trong `restaurants/` được dọn mỗi test.
- **Hỏi trước khi chạy** (câu hỏi xin phép, không phải điểm dừng duyệt; một lần ở T090): `scripts/seed-sample-data.ps1 -Apply`, `scripts/clean-test-data.ps1 -Apply`, dừng Redis (`-WithRedisStop`), dựng image, `docker compose up`, smoke chế độ Docker. Sinh viên không đồng ý thì không chạy, ghi "không chạy (sinh viên chưa cho phép)" vào Kết quả.
- **Git**: không commit, không `git add` khi sinh viên chưa yêu cầu; không dòng `Co-Authored-By`, không dòng "Generated with". Khi sinh viên yêu cầu `git add` chỉ thêm đúng tệp của 007 theo tên; không `git add -A`, `git add .`; không đụng `.claude/settings.json`, `docs/dac-ta-use-case-chi-tiet-p4.md`, `docs/dac-ta-use-case-chi-tiet-p5.md`, `docs/cat-giam-pham-vi.md`.

## Việc chưa đo (đo khi làm, ghi vào dòng "Kết quả" của task nêu)

| # | Điều chưa đo | Task đo |
|---|--------------|---------|
| 1 | Hai phần tệp cùng tên `image`: Spring gắn thế nào | T041 |
| 2 | `@MockitoSpyBean` trên `RestaurantRepository` ép rollback sau `invalidateAfterCommit` | T044 |
| 3 | Chuỗi JSON có ký tự thay thế đơn lẻ (lone surrogate) trong `description` có thành `500` không | T064 |
| 4 | Thư mục `restaurants/` tạo được trong volume Docker | T096 |
| 5 | Thời gian đặt ảnh 5 MiB (SC-001, dưới 5 giây) | T093 |
| 6 | Bộ đọc chặt của `CacheEnvelope` có từ chối bản `v = 2` thiếu `hasLogo` hoặc `hasCover` không | T016 |

---

## Phase 1: Nền (ánh xạ, kho ảnh, chuẩn hóa mô tả, test phụ trợ)

**Purpose**: Thêm ánh xạ ba cột, kho con `restaurants/`, chuẩn hóa mô tả, đổi phạm vi truy cập bốn hàm của 005. **Chưa trường mới nào ra phản hồi**; mọi test cũ giữ nguyên và phải xanh. Kết thúc bằng **điểm dừng duyệt T014**.

- [x] T001 Xác nhận đang ở nhánh `007-anh-mo-ta-quan` (`git branch --show-current`) và đo nền trước khi đổi gì: chạy `.\mvnw test` tại gốc, ghi số test từng module vào bảng "Số test theo Phase" (dòng "Mốc trước 007") ở cuối tệp này (kỳ vọng 1982, 358, 174, 2; 0 lỗi). Số khác kỳ vọng hoặc có test đỏ sẵn thì **dừng và báo**. Không sửa tệp nào ngoài tệp này
- [x] T002 Sửa **đúng ba dòng**, không sửa gì khác trong spec (D79 và "Điểm cần xem lại" số 3, 4): (a) `specs/007-anh-mo-ta-quan/spec.md` dòng 3, "Feature Branch": bỏ phần ngoặc "(chưa tạo nhánh; đang ở nhánh `006-khach-xem-quan`)", để `**Feature Branch**: \`007-anh-mo-ta-quan\``; (b) cùng tệp, mục Clarifications, dòng "Q: Giao diện và kiểm thử?" (dòng 24): "dữ liệu mẫu có ảnh giữ chỗ cho 12 quán mẫu" thành "dữ liệu mẫu có ảnh giữ chỗ cho 11 quán mẫu công khai"; (c) `specs/007-anh-mo-ta-quan/checklists/requirements.md` dòng "Chưa tạo nhánh git." (dòng 40) thành "Nhánh git `007-anh-mo-ta-quan` đã tạo và đang dùng." Sau khi sửa, `git diff --stat` cho hai tệp này chỉ hiện đúng ba dòng đổi
- [x] T003 Mở rộng tệp hỗ trợ test, **sau T008** vì dùng `RestaurantImageStorage` (chỉ **thêm**, hàm cũ không đổi): `<test>/support/RestaurantFixtures.java`: hàm dựng quán có `description`, `logoKey`, `coverKey` (theo cách hàm hiện có của lớp, đọc lớp trước; ghi trực tiếp qua `RestaurantRepository` hoặc SQL như hàm cũ) và hàm dựng quán có ảnh thật: ghi một ảnh JPEG nhỏ vào kho con qua `RestaurantImageStorage` (sau T008) rồi đặt khóa tệp trả về; `<test>/support/StoreState.java`: hàm trả danh sách tệp thường dưới `restaurants/` (đường dẫn tương đối, không có `.part`). `RestaurantIntegrationTest` **không** sửa (đã dọn đệ quy)
- [x] T004 [P] Viết test đơn vị `<test>/restaurant/RestaurantDescriptionRulesTest.java` cho `InputNormalizer.restaurantDescription(String)` (đỏ trước; D74, FR-003, C4): `"a\r\nb"` thành `"a\nb"`; `"  abc  "` thành `"abc"`; `""`, `"   "`, `"\n\n"` thành giá trị `null` (xóa) không lỗi; mỗi ký tự điều khiển `Cc` khác `\n` (U+0000 đến U+0009, U+000B đến U+001F, U+007F đến U+009F; kể cả tab, `\r` đứng riêng sau bước đổi `\r\n`, NUL, U+0085) trả lỗi `FieldError("description", "Mô tả không được chứa ký tự điều khiển (kể cả tab)")`; kiểm ký tự điều khiển chạy **trên cả chuỗi trước khi cắt khoảng trắng** (`"abc\t"` và `"\tabc"` bị từ chối; `" abc\n"` được nhận và cắt thành `"abc"`); đúng 500 code point được nhận, 501 bị `FieldError("description", "Mô tả tối đa 500 ký tự")`; 500 emoji (mỗi ký tự 2 đơn vị UTF-16) được nhận, 501 bị từ chối; `\n` tính một code point; `<`, `&`, chữ có dấu, U+200E, U+202E, U+2028, U+2029 được nhận nguyên văn (chỉ nhóm `Cc` bị loại); mô tả hợp lệ không chứa `\r`; hằng `InputNormalizer.RESTAURANT_DESCRIPTION_MAX_LENGTH` bằng 500 và `DESCRIPTION_MAX_LENGTH` của món vẫn 1000
- [x] T005 [P] Viết test đơn vị `<test>/storage/RestaurantImageStorageTest.java` theo mẫu `DishImageStorageTest` (đỏ trước; D67): thư mục gốc là `<app.dish-images.dir>/restaurants` và tự được tạo ở lần `store` đầu; tên tệp `<UUID>.jpg` hoặc `<UUID>.png` theo **nội dung thật**, ghi `.part` rồi đổi tên nguyên tử, không còn `.part`; tệp quá `max-file-bytes` (5 242 880 byte) bị từ chối và không để lại tệp, đúng 5 242 880 byte được nhận; `resolve` và `delete` chỉ nhận khóa là con trực tiếp của `restaurants/` (khóa có `..`, `/`, `\` bị từ chối); `RestaurantImageStorage.delete` không xóa được tệp của kho ảnh món ở thư mục cha và ngược lại; tên tệp gốc không xuất hiện ở đâu
- [x] T006 [P] Viết test tích hợp `<test>/restaurant/RestaurantMediaMappingTest.java` (đỏ trước vì chưa có trường; D62; kế thừa `RestaurantIntegrationTest`): ngữ cảnh Spring khởi động được với `ddl-auto=validate` (không `V4`); `Restaurant.description`, `logoKey`, `coverKey` ghi và đọc lại đúng qua `RestaurantRepository` vào các cột `description`, `logo_url`, `cover_image_url`; mô tả 500 emoji lưu vào `VARCHAR(1000)` và đọc lại đủ; hồ sơ mới tạo qua `Restaurant.newPending` có ba trường `null` và `INSERT` không lỗi; cập nhật `description` **không** đổi `search_text` (trigger chỉ chạy khi đổi `name`); đổi ba trường tăng `version` đúng 1 khi gọi `markUpdated` rồi `saveAndFlush`; `TableDump` các bảng khác của quán không đổi
- [x] T007 Thêm vào `<main>/restaurant/Restaurant.java` ba trường, getter, setter (D62): `description` (`@Column(name = "description", length = 1000)`, `String`, cho phép `null`), `logoKey` (`@Column(name = "logo_url", length = 500)`), `coverKey` (`@Column(name = "cover_image_url", length = 500)`); cả ba cho phép `null`; `Restaurant.newPending` **không** đặt chúng; sửa chú thích lớp (không còn nói "không ánh xạ ba cột"); khóa tệp là `<UUID>.<jpg|png>` (40 ký tự), không phải URL. T006 xanh; toàn bộ test cũ vẫn xanh
- [x] T008 [P] Tạo `<main>/storage/RestaurantImageStorage.java` (D67): `@Component`, `extends FileStore`, gốc `properties.dir().resolve("restaurants")` từ `DishImageProperties`, giới hạn `properties.maxFileBytes()`, nhãn log "ảnh quán"; **không** thêm thuộc tính cấu hình, **không** đổi `docker-compose.yml`, `.env.example`, `application.yml`; `isAllowedImage` dùng lại `DishImageStorage.isAllowedImage` (không chép). T005 xanh
- [x] T009 [P] Thêm vào `<main>/restaurant/InputNormalizer.java` (D74): hằng `RESTAURANT_DESCRIPTION_MAX_LENGTH = 500` và hàm `restaurantDescription(String raw)` trả record lồng gồm `String value` (có thể `null`) và `List<FieldError> errors` (`vn.giaodoan.restaurant.web.FieldError`); thứ tự đúng như data-model: đổi `\r\n` thành `\n` → từ chối ký tự `Character.getType == CONTROL` khác `\n` trên **cả chuỗi** → `String.strip()` → trống thì `value = null` → `codePointCount` lớn hơn 500 thì lỗi; thông điệp nguyên văn như T004; không đụng `dishDescription`, `descriptionTooLong`, `DESCRIPTION_MAX_LENGTH`. T004 xanh
- [x] T010 Đổi **chỉ phạm vi truy cập** (D68, không đổi thân hàm) bốn hàm của 005 từ package-private sang `public static`: `DishForm.checkSize`, `DishForm.detectType` (`<main>/menu/DishForm.java`), `DishImageService.contentTypeOf`, `DishImageService.matches` (`<main>/menu/DishImageService.java`); thêm một dòng Javadoc nói hàm được 007 dùng lại. `git diff` hai tệp này chỉ hiện đổi từ khóa truy cập và Javadoc
- [x] T011 Chạy `.\mvnw -pl restaurant-service test -Dtest="RestaurantDescriptionRulesTest,RestaurantImageStorageTest,RestaurantMediaMappingTest"`: ba lớp xanh
- [x] T012 Chạy toàn bộ test mọi module bằng `.\mvnw test` tại gốc; ghi số test vào dòng "Phase 1" của bảng "Số test theo Phase": `restaurant-service` lớn hơn hoặc bằng 1982 cộng số test mới, `api-gateway` 358, `identity-service` 174, `discovery-server` 2; 0 lỗi, không test bị bỏ qua mới; **chưa trường mới nào ở bất kỳ phản hồi** (kiểm bằng việc mọi test cũ vẫn xanh nguyên văn)
  - Kết quả (2026-12-07): lần chạy 1 có 1 test đỏ `RedisDownTest.everyWriteSucceedsWhileRedisIsStopped` (W02 mất 2184 ms, ngưỡng 1500 ms; tổng 2097 test, 1 lỗi); chạy riêng `RedisDownTest` W02 = 42 ms; chạy lại toàn bộ `.\mvnw test`: restaurant-service 2097 (1982 cũ + 115 mới: 88 + 8 + 19), api-gateway 358, identity-service 174, discovery-server 2; 0 lỗi, 0 bị bỏ qua; BUILD SUCCESS. Nghi do thời gian đo ngưỡng của máy lúc đó, không do thay đổi của 007.
- [x] T013 Kiểm đột biến Phase 1: bảng "Kế hoạch kiểm đột biến" của plan **không có dòng** cho Phase 1; ghi "không có", không tự thêm
  - Kết quả: không có (plan không có dòng đột biến cho Phase 1; không thêm).
- [x] T014 **ĐIỂM DỪNG Phase 1 (nền)**: chạy `git status --short` và `git diff --stat` để chắc chỉ có tệp của 007, **không** `V4`, không `pom.xml`, không `docker-compose.yml`; cập nhật ô đánh dấu trong tệp này; báo cáo cho sinh viên: số test từng module, tệp đã tạo và đổi, kết quả T002, chỗ lệch plan; **không sang Phase 2 khi chưa được duyệt**

---

## Phase 2: Trường mới ở phản hồi, phong bì đệm `v` 2, Gateway

**Purpose**: `RestaurantView`, P1, P3 thêm trường; phong bì chi tiết quán `v` 2; sáu sửa test cũ E1–E6; hai mẫu công khai và hai route ở Gateway.

**Phụ thuộc**: Phase 1 đã được duyệt.

### Tests (viết trước, thấy đỏ)

- [ ] T015 [P] Viết test đơn vị `<test>/cache/CacheEnvelopeVersionTest.java` (D72, đỏ trước): `CacheEnvelope(JsonMapper)` (hàm tạo cũ) vẫn ghi `{"v":1,"data":...}`; `CacheEnvelope(JsonMapper, int version)` với 2 ghi `{"v":2,"data":...}`; phong bì `v` 2 đọc bản `v` 1 là **hỏng**, và ngược lại; `PublicCacheKeys` trả phiên bản 2 cho loại `restaurant:detail`, 1 cho `restaurant:menu`, `restaurant:gen` và `cuisine-types`. `CacheEnvelopeTest` cũ không bị sửa
- [ ] T016 [P] Viết test `<test>/publicview/PublicDetailCacheVersionTest.java` kế thừa `PublicWriteTestBase` (D72, FR-015, US4 kịch bản 3, đỏ trước; **đo việc chưa đo #6**): đặt tay khóa `restaurant:detail::{id}` là `{"v":1,"data":<chi tiết kiểu 006, thiếu ba trường mới>}`, đọc `GET /restaurants/{id}` qua HTTP: phản hồi đủ ba trường mới, khóa nay chứa `{"v":2,...}`, không có lỗi cho người gọi; bản `v` 2 **thiếu** `hasLogo` (hoặc `hasCover`) bị coi là hỏng và thay (nếu bộ đọc **không** từ chối trường `boolean` thiếu thì đổi hai trường trong `PublicRestaurantDetail` sang `Boolean` và kiểm `nonNull` ở `isComplete`; ghi kết quả đo vào Kết quả); bản `v` 2 thiếu `description` (`null` hợp lệ khi trường có mặt) được nhận; `restaurant:menu::{id}` đặt tay `v` 1 **không** bị thay và vẫn được nhận; danh sách loại hình `v` 1 vẫn được nhận; 100 lần đọc liên tiếp không để lại khóa `v` 1
  - Kết quả đo #6: _chưa làm_
- [ ] T017 [P] Viết test `<test>/restaurant/RestaurantViewMediaFieldsTest.java` (D75, FR-009, đỏ trước): `GET /restaurants/me` trả thêm `description` (chuỗi hoặc `null`), `hasLogo`, `hasCover` **ở cuối** bản ghi (sau `documents`), mọi trường cũ giữ tên, kiểu, thứ tự tương đối; quán chưa có gì: `description` là `null` (trường có mặt), hai cờ `false`; quán có (dựng bằng fixture T003): giá trị đúng; **không** có `logoKey`, `coverKey`, `logoUrl`, `coverImageUrl`, đường dẫn hay tên tệp ở bất kỳ độ sâu nào; các phản hồi cùng bản ghi (`POST /restaurants/me`, `PUT /restaurants/me`, `PUT /restaurants/me/operating-status`, `POST /restaurants/me/resubmit`, `GET /admin/restaurants/{id}`, duyệt, từ chối) đều có ba trường; `RestaurantView.toString` không chứa mô tả
- [ ] T018 [P] Viết test `<test>/publicview/PublicRestaurantMediaFieldsTest.java` (D71, FR-010, SC-004, đỏ trước; dữ liệu dựng bằng fixture T003): P1 mỗi phần tử có `hasLogo` **ở cuối** và đúng giá trị (quán có logo, không có, chỉ có ảnh bìa), kể cả khi có `q`, `cuisine`, `minPrice`, `maxPrice`; cờ **không đổi** thứ tự, phân trang, `totalElements`; P1 **không** có `hasCover` hay `description`; P3 có `hasLogo`, `hasCover`, `description` ở cuối, `description` là `null` khi chưa có (trường có mặt) và không phải chuỗi rỗng, giữ nguyên văn có `\n`, `<`, `&`; P2 (tìm món) và P4 (thực đơn) **không đổi** (kiểm tập trường nguyên văn như 006, không `hasLogo` trong `restaurant` lồng); không phản hồi nào có `phone`, `ownerId`, khóa tệp, đường dẫn; **số câu SQL** (dùng `SqlStatements`): P1 3 (4 khi có `q`), P2 3, P3 1, P4 2, đúng như 006
- [ ] T019 Sửa test cũ **E1** (D77) `<test>/publicview/PublicCacheTest.java`: hàm `envelopeData` (dòng 66 đến 72) nhận phiên bản kỳ vọng; khóa `restaurant:detail` kỳ vọng `v` 2 (khẳng định `assertThat(envelope.get("v").asInt()).isEqualTo(...)` và cắt chuỗi `{"v":2,"data":`), thực đơn giữ 1; không đổi ý nghĩa kiểm tra nào khác. Các ca bản hỏng dòng 182 và 183 giữ nguyên
- [ ] T020 Sửa test cũ **E2** `<test>/support/PublicResponseAssertions.java`: cho phép `description` ở **gốc phản hồi chi tiết quán** (`$.description`) ngoài ngoại lệ món trong thực đơn; vẫn cấm `description` ở danh sách, tìm món, và mọi chỗ khác; thêm `hasLogo`, `hasCover` **không** vào danh sách cấm (cờ hợp lệ) nhưng `logoKey`, `coverKey`, `logo_url`, `cover_image_url` vào danh sách cấm; cập nhật Javadoc. Hai mục `PublicRestaurantListTest` dòng 142 đến 145 kiểm chính hàm này và **không** sửa (vẫn đòi `description` bị cấm ở danh sách)
- [ ] T021 Sửa test cũ **E3** hằng `RESTAURANT_VIEW_FIELDS` ở `<test>/restaurant/SubmitRestaurantTest.java` (dòng 47) và `<test>/restaurant/ViewMyRestaurantTest.java` (dòng 37): thêm `description`, `hasLogo`, `hasCover` đúng thứ tự cuối bản ghi (các test `AdminDetailTest`, `ReviewRestaurantTest`, `ApprovedRestaurantEditTest`, `OperatingStatusTest`, `RejectedEditAndUploadTest`, `ResubmitTest` dùng lại hằng này nên **không** sửa)
- [ ] T022 Sửa test cũ **E4** `<test>/restaurant/ViewMyRestaurantTest.java` test `noDescriptionImageOrOpeningHoursFieldAppears` (dòng 294 đến 297): bỏ `description` khỏi danh sách `doesNotContain`; giữ `logoUrl`, `coverImageUrl`, `openTime`, `closeTime` (mô tả giờ có mặt; đường ảnh và giờ mở cửa vẫn không bao giờ lộ). Giữ nguyên tên test để không phá truy vết
- [ ] T023 Sửa test cũ **E5** `<test>/publicview/PublicRestaurantListTest.java` dòng 76: tập trường của một quán thêm `hasLogo`
- [ ] T024 Sửa test cũ **E6** `<test>/publicview/PublicRestaurantDetailMenuTest.java` dòng 89: tập trường chi tiết thêm `hasLogo`, `hasCover`, `description`
- [ ] T025 [P] Sửa tệp hỗ trợ `api-gateway/src/test/java/vn/giaodoan/gateway/mockservice/MockDownstreamController.java` (chỉ **thêm**): một handler đếm byte cho `PUT /restaurants/me/logo` và `PUT /restaurants/me/cover` theo mẫu handler tải ảnh món (dòng 103 đến 110), để test biết yêu cầu đã đi qua route tải ảnh quán; các phương thức và đường khác vẫn do `echo` trả (mẫu `/restaurants/**`)
- [ ] T026 [P] Viết test `api-gateway/src/test/java/vn/giaodoan/gateway/security/RestaurantImageRoutesTest.java` theo mẫu `PublicRestaurantRoutesTest` và `DishRoutesTest` (D70, FR-016, đỏ trước): `GET /api/restaurant-service/restaurants/42/logo` và `/cover` không token, token sai, token hết hạn đều qua tới service; `X-User-Id`, `X-User-Roles` giả bị xóa; `{id}` là `abc`, `1a`, `-1`, `me`, `4.2` không khớp mẫu công khai nên **không token thì `401`**; `/restaurants/me/logo` và `/restaurants/me/cover` không token `401`, token `CUSTOMER` `403`, token `MERCHANT` qua; `PUT`, `DELETE`, `POST` tới `/restaurants/42/logo` **không** bị Gateway chặn (mẫu công khai khớp mọi phương thức) nhưng service (mock) nhận được, ghi chú trong test rằng service trả `405` (cảnh báo của `gateway-http.md`); các đường công khai của 001 đến 006 không đổi
- [ ] T027 [P] Viết test `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/RestaurantImageRouteRateLimitTest.java` theo mẫu `DishImageRouteRateLimitTest` (D70, SC-007, đỏ trước): 30 `GET` liên tiếp tới `/restaurants/42/logo` và `/cover` từ một địa chỉ không có `429`, không có tiêu đề `X-RateLimit-Remaining`; `DELETE` hoặc `POST` tới cùng đường rơi route chung và **vẫn** có `X-RateLimit-Remaining`; các đường công khai khác (`/cuisine-types`) vẫn còn giới hạn
- [ ] T028 [P] Viết test `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/RestaurantImageUploadRouteTest.java` theo mẫu `DishUploadRouteTest` (D70, FR-016, đỏ trước): `PUT /restaurants/me/logo` và `/cover` với `Content-Length` 5 MiB, đúng 6 MiB (6 291 456 byte) qua; 6 MiB cộng 1 byte `413`; 22 MiB `413`; `PUT /restaurants/me/description` 2 MiB `413` (route chung 1MB); `DELETE` và `GET` tới `/restaurants/me/logo` giữ route chung; `PUT` tới logo vẫn có giới hạn tần suất (`X-RateLimit-Remaining`); route tải ảnh món (`POST` và `PUT /restaurants/me/dishes...`) và route nộp hồ sơ 21MB không hồi quy

### Implementation

- [ ] T029 Sửa `<main>/restaurant/RestaurantView.java` và `<main>/restaurant/RestaurantViewMapper.java` (D75): thêm `String description`, `boolean hasLogo`, `boolean hasCover` **ở cuối** bản ghi (sau `documents`); mapper điền `description` từ entity, cờ từ `logoKey != null`, `coverKey != null`; **không** trường nào chứa khóa tệp; `toString` không đổi. T017 xanh
- [ ] T030 Sửa `<main>/cache/CacheEnvelope.java`, `<main>/cache/PublicCacheKeys.java`, `<main>/cache/PublicCache.java` (D72): `CacheEnvelope` thêm hàm tạo `(JsonMapper, int version)`, hàm tạo `(JsonMapper)` giữ `version = 1` và `VERSION` không đổi cho ai đang dùng; `PublicCacheKeys` thêm hàm tĩnh trả phiên bản theo loại khóa (`restaurant:detail` là 2, còn lại 1); `PublicCache` giữ hai phong bì và chọn theo loại khóa của `dataKey` cho mọi đọc, ghi, xóa bản hỏng; bản `v` 1 của chi tiết quán còn trong Redis đi nhánh "hỏng": xóa rồi đọc database và nạp lại. T015 và T016 xanh sau T031 và T032; `CacheEnvelopeTest`, `CuisineTypeCacheTest`, `PublicCacheTest` (sau T019) xanh
- [ ] T031 Sửa `<main>/publicview/PublicRestaurantItem.java` và `<main>/publicview/PublicRestaurantQuery.java` (D71): `PublicRestaurantItem` thêm `boolean hasLogo` **ở cuối**; `PAGE_COLUMNS` thêm `(r.logo_url IS NOT NULL) AS has_logo` và bộ ánh xạ hàng điền cờ; `RANK_ORDER`, `ORDER_AND_PAGE`, `FROM_VISIBLE`, câu đếm **không đổi**; số câu SQL không tăng
- [ ] T032 Sửa `<main>/publicview/PublicRestaurantDetail.java` và câu `DETAIL` trong `<main>/publicview/PublicRestaurantQuery.java` (D71, D72; sau T031 vì cùng tệp): record thêm `boolean hasLogo`, `boolean hasCover`, `String description` **ở cuối**; `DETAIL` thêm `(r.logo_url IS NOT NULL) AS has_logo`, `(r.cover_image_url IS NOT NULL) AS has_cover`, `r.description`; `isComplete` **không** đòi `description` khác `null`; cập nhật chú thích "thêm trường thì tăng `v`" cho khớp. P2 và P4 **không** sửa. T016, T018 xanh
- [ ] T033 Sửa `api-gateway/src/test/resources/application-test.yml` (D70): thêm hai mẫu vào `app.gateway.public-paths`: `/api/restaurant-service/restaurants/{id:[0-9]+}/logo` và `/api/restaurant-service/restaurants/{id:[0-9]+}/cover`; tệp này chép lại cả danh sách nên **phải thêm ở đây**
- [ ] T034 Sửa `api-gateway/src/main/resources/application.yml` (D70, [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 1): thêm cùng hai mẫu vào `app.gateway.public-paths`; thêm route `restaurant-service-restaurant-image` (`Path` hai mẫu trên, `Method=GET`, `StripPrefix=2`, `RequestSize` 1MB, **không** `RequestRateLimiter`) đặt cạnh `restaurant-service-dish-image`; thêm route `restaurant-service-restaurant-image-upload` (`Path` `/api/restaurant-service/restaurants/me/logo` và `/cover`, `Method=PUT`, `StripPrefix=2`, `RequestSize` 6MB, giữ `RequestRateLimiter`) đặt cạnh `restaurant-service-dish-upload`; cả hai đứng **trước** route chung `restaurant-service`; không đổi `role-rules`, không đổi mã Java. Thứ tự route cuối đúng như gateway-delta.md. T026 đến T028 xanh
- [ ] T035 Chạy `.\mvnw -pl restaurant-service test` (toàn bộ, gồm E1 đến E6 và các test mới của Phase 2, mọi test cũ xanh) rồi `.\mvnw -pl api-gateway test`

### Kết thúc Phase 2

- [ ] T036 Chạy `.\mvnw test` tại gốc; ghi số test vào dòng "Phase 2" của bảng "Số test theo Phase": không số nào nhỏ hơn Phase 1, 0 lỗi
- [ ] T037 **ĐỘT BIẾN** `v` của phong bì chi tiết quán (D78, nhóm Bắt buộc): chạy `git hash-object` cho tệp giữ phiên bản của loại `restaurant:detail` (`<main>/cache/PublicCacheKeys.java`; nếu hằng nằm ở tệp khác thì tệp đó); đổi tạm phiên bản 2 của `restaurant:detail` về 1; chạy `PublicDetailCacheVersionTest,CacheEnvelopeVersionTest`: **phải đỏ**; hoàn nguyên, chạy lại xanh, ghi Kết quả
  - Kết quả: _chưa làm_
- [ ] T038 **ĐỘT BIẾN** mẫu Gateway (D78, nhóm Bắt buộc): chạy `git hash-object api-gateway/src/test/resources/application-test.yml`; đổi tạm **cả hai** mẫu `{id:[0-9]+}` của ảnh quán thành `{id}`; chạy `RestaurantImageRoutesTest`: **phải đỏ** (`{id}` không phải số, `me` thành công khai, `/restaurants/me/logo` không token không còn `401`); hoàn nguyên, chạy lại xanh, ghi Kết quả. Ghi chú: `application.yml` thật được kiểm bằng smoke qua Gateway thật (T093), test dùng bản sao ở `application-test.yml`
  - Kết quả: _chưa làm_
- [ ] T039 Chốt Phase 2 (**không dừng**): đối chiếu ba mã băm của T037 và T038 (trước bằng sau hoàn nguyên); cập nhật ô đánh dấu; ghi số test, tệp đã đổi, chỗ lệch plan để báo cáo chung ở T107; làm tiếp Phase 3

---

## Phase 3: User Story 1 - Chủ quán đặt, thay, xóa logo và ảnh bìa (Priority: P1) 🎯 MVP

**Goal**: Sáu đường M1 đến M6 và hai đường ảnh công khai; ghi tệp rồi DB, dọn tệp đúng lúc; bốn điểm xóa đệm W18 đến W21.

**Independent Test**: Chủ quán có quán `APPROVED` đặt logo hợp lệ: hồ sơ báo `hasLogo`; đặt ảnh bìa: `hasCover`; thay logo: ảnh mới thay ảnh cũ, tệp cũ bị dọn; xóa logo: không còn logo, ảnh bìa còn; khách chưa đăng nhập xin được đúng ảnh; mọi lỗi theo hợp đồng và không để lại tệp mồ côi.

**Phụ thuộc**: Phase 2.

### Tests for User Story 1 (viết trước, thấy đỏ)

- [ ] T040 [P] [US1] Viết test `<test>/restaurant/RestaurantImageWriteTest.java` kế thừa `MerchantIntegrationTest` (Story 1 kịch bản 1 đến 4, SC-001, đỏ trước): đặt logo JPEG rồi PNG hợp lệ cho quán `APPROVED` và `REJECTED`: `200`, `RestaurantView` có `hasLogo = true`, `version` mới bằng cũ cộng đúng 1, `approvalStatus`, `submittedAt`, `reviewedAt` không đổi, quán **không** vào hàng chờ của Admin, **không** dòng outbox mới (`TableDump` bảng outbox và mọi bảng khác không đổi trừ `restaurants`); tệp lưu trong `restaurants/` tên `<UUID>.<jpg|png>` theo nội dung thật, đúng một tệp; khóa tệp trong cột `logo_url` **không** xuất hiện trong thân phản hồi; thay logo: khóa mới khác khóa cũ, tệp cũ biến mất **sau** commit, vẫn đúng một tệp; logo và ảnh bìa độc lập (đặt, thay, xóa cái này không đổi cái kia); xóa logo có ảnh: `200`, `hasLogo = false`, cột `NULL`, tệp bị xóa, `version` cộng 1, ảnh bìa còn; **xóa ảnh chưa có**: `200`, hồ sơ hiện tại, **`version` không đổi**, `TableDump` không đổi, kho không đổi (C2); đặt ảnh đúng byte đang có vẫn là ghi (khóa mới, `version` cộng 1); ảnh đúng 5 242 880 byte được nhận; thời gian đặt ảnh 5 MiB được đo và ghi lại (không khẳng định ngưỡng ở đây)
- [ ] T041 [P] [US1] Viết test `<test>/restaurant/RestaurantImageErrorsTest.java` (Story 1 kịch bản 5, C3, SC-002, đỏ trước; **đo việc chưa đo #1**): tệp văn bản, PDF, tệp thực thi đổi đuôi `.jpg`, JPEG đổi đuôi `.png` (nhận, lưu theo loại thật), `Content-Type` khai báo mâu thuẫn nội dung (từ chối), `application/octet-stream` hoặc thiếu (coi như không khai báo), tệp rỗng, thiếu phần `image`, phần tệp tên khác (`file`), **hai phần `image`**, `version` thiếu, `version` không phải số hoặc quá 18 chữ số hoặc âm, `version` và `image` cùng sai (một phản hồi `400` gom hai lỗi); mã và thông điệp đúng contracts: sai loại và rỗng `400 VALIDATION_ERROR` tại `image` ("Ảnh phải là JPEG hoặc PNG", "Ảnh không được rỗng", "Thiếu ảnh"), 5 242 881 byte `413 PAYLOAD_TOO_LARGE` tại `image` ("Ảnh vượt quá 5 MiB"), thân quá `max-request-size` `413` không có `errors[]`; thứ tự lỗi đúng các bậc của [contracts/merchant-media-api.md](contracts/merchant-media-api.md) mục 2: **bậc 2** `400` (`version` thiếu hoặc không hợp lệ, thiếu phần `image`, hai phần `image` trở lên; mọi lỗi cùng bậc gom một phản hồi), **bậc 3** `413` (ảnh quá 5 MiB, **kể cả ảnh sai loại**), **bậc 4** `400` tại `image` (rỗng, sai loại, khai báo mâu thuẫn), rồi **bậc 5** `404` (chưa có quán), rồi **bậc 6** `409`; thêm một ca kiểm rõ: **ảnh quá 5 MiB mà sai loại (ví dụ 5 242 881 byte văn bản) phải ra `413`, không phải `400`**; mọi ca lỗi: quán, ảnh cũ và kho **không đổi**, không `.part`, không tệp mồ côi; thân lỗi không chứa khóa, đường dẫn, tên tệp gốc. Hai phần `image`: ghi **kết quả đo** (Spring lấy phần đầu hay báo lỗi) và nếu không có lỗi tại `image` thì bổ sung kiểm số phần `image` trong controller (T054) để trả `400` tại `image` (C3)
  - Kết quả đo #1: _chưa làm_
- [ ] T042 [P] [US1] Viết test `<test>/restaurant/RestaurantMediaStateMatrixTest.java` (Story 1 kịch bản 6 và 7, FR-006, FR-007, đỏ trước): ma trận **trạng thái hồ sơ (`PENDING` khóa, `REJECTED` được, `APPROVED` được) × bốn thao tác ảnh (đặt hoặc thay logo, xóa logo, đặt hoặc thay ảnh bìa, xóa ảnh bìa) = 12 ca**: `PENDING` `409 RESTAURANT_LOCKED` và **không đổi gì** (kể cả xóa ảnh chưa có: vẫn `409`, không phải `200`); `REJECTED`, `APPROVED` `200`; `STALE_VERSION` đứng **trước** `RESTAURANT_LOCKED` (quán `PENDING` gửi `version` cũ nhận `409 STALE_VERSION`); chưa có quán `404 RESTAURANT_NOT_FOUND` ("Bạn chưa nộp hồ sơ nhà hàng"); quán `PAUSED` vẫn đặt được; sau mỗi ca bị từ chối: `TableDump` và kho không đổi. (Phase 4 sẽ mở rộng thêm sáu ca của mô tả ở T065)
- [ ] T043 [P] [US1] Viết test `<test>/restaurant/RestaurantMediaOwnershipTest.java` (Story 1 kịch bản 10, FR-006, đỏ trước): không có tham số mã quán ở mọi đường M1 đến M6; `X-User-Id` của chủ quán B chỉ động vào quán B (quán A không đổi); thiếu `X-User-Id` `401`; vai trò `CUSTOMER` hoặc `ADMIN` `403`; gửi kèm trường `restaurantId` hay `ownerId` trong biểu mẫu bị bỏ qua; phương thức khác trên các đường này `405 METHOD_NOT_ALLOWED`. (Phase 4 mở rộng cho M7 ở T066)
- [ ] T044 [P] [US1] Viết test `<test>/restaurant/RestaurantMediaAtomicityTest.java` có `@DirtiesContext(classMode = AFTER_CLASS)` (Story 1 kịch bản 9, FR-005, đỏ trước; **đo việc chưa đo #2**), theo mẫu `DishAtomicityTest`: ép lỗi ghi tệp (kho không ghi được): `500`, ảnh cũ còn dùng được (`GET /restaurants/me/logo` vẫn trả ảnh cũ), không `.part`, không tệp mới; ép lỗi DB **sau** khi tệp mới đã ghi (spy bean ném ở bước `saveAndFlush` hoặc ngay sau `invalidateAfterCommit`): rollback, tệp mới bị xóa, tệp cũ còn, cột không đổi, `version` không đổi; **ép rollback sau khi đã đăng ký xóa đệm**: bản đệm và số thế hệ không đổi (cần `@MockitoSpyBean`; thử trên `RestaurantRepository`; nếu không được thì spy `RestaurantViewMapper` gọi trong giao dịch của `RestaurantMediaWriter`, ghi cách đã dùng); dọn tệp cũ thất bại sau commit (`delete` ném lỗi): thao tác vẫn `200`, chỉ một dòng log cảnh báo **không chứa khóa tệp**, tệp cũ thành mồ côi (hạn chế đã biết, như 005); xóa ảnh thất bại ở bước xóa tệp sau commit cũng vậy
  - Kết quả đo #2: _chưa làm_
- [ ] T045 [P] [US1] Viết test `<test>/restaurant/ConcurrentRestaurantMediaTest.java` (Story 1 kịch bản 8, SC-006, đỏ trước), theo mẫu `ConcurrentDishEditTest`: hai `PUT /restaurants/me/logo` cùng `version` chạy song song nhiều vòng: đúng một `200`, một `409 STALE_VERSION`, đúng một tệp trong `restaurants/`, tệp của yêu cầu thua bị xóa, cột trỏ đúng tệp còn lại; logo và ảnh bìa song song cùng `version`: đúng một thành công; đặt logo song song với xóa logo: kết quả nhất quán, số tệp bằng số cột khác `NULL`; không bao giờ hai logo; sau mỗi vòng số tệp trong `restaurants/` bằng số cột ảnh khác `NULL`. (Phase 4 thêm ca mô tả ở T067)
- [ ] T046 [P] [US1] Viết test `<test>/restaurant/OwnerRestaurantImageServingTest.java` theo mẫu `OwnerDishImageTest` (FR-009, Story 1 kịch bản 11, đỏ trước): `GET /restaurants/me/logo` và `/cover` ở **mọi trạng thái hồ sơ** (`PENDING`, `REJECTED`, `APPROVED`) khi có ảnh: `200`, `Content-Type` theo nội dung thật, `Cache-Control: private, no-cache`, `ETag: "<khóa tệp>"`, `Content-Disposition: inline`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, `Content-Length` đúng; `If-None-Match` khớp `304`; `HEAD` không thân; chưa có quán `404` ("Bạn chưa nộp hồ sơ nhà hàng"); có quán chưa có ảnh `404` ("Quán chưa có logo", "Quán chưa có ảnh bìa"), cùng code `RESTAURANT_NOT_FOUND`; tệp mất khỏi kho `500 IMAGE_FILE_MISSING` ("Không đọc được ảnh quán"), log ghi mã quán không ghi khóa; chủ quán A không xem được ảnh của quán B (luôn là quán của mình)
- [ ] T047 [P] [US1] Viết test `<test>/publicview/PublicRestaurantImageTest.java` (FR-012, SC-003, đỏ trước), theo mẫu `DishImageServingTest`: ma trận **trạng thái quán (không tồn tại, `PENDING`, `REJECTED`, `APPROVED`, `APPROVED` tạm ngưng nhận đơn) × có ảnh hoặc không** cho cả `/restaurants/{id}/logo` và `/cover`: chỉ `APPROVED` có ảnh đó trả `200` (kể cả `PAUSED`), mọi trường hợp khác trả **cùng một thân** `404 RESTAURANT_NOT_FOUND` "Không tìm thấy ảnh quán" (so sánh `code`, `message`, tập trường, không phân biệt được các trường hợp), kể cả quán `REJECTED` đã đặt ảnh; mã không phải số (`abc`, `1a`, `-1`, số quá 64 bit) `404` cùng thân; `007` đọc như `7`; điều kiện kiểm **trước** `If-None-Match`: quán ẩn không bao giờ `304` dù `ETag` khớp; tiêu đề đúng bảng ở public-image-api mục 3 (`Cache-Control: public, max-age=60`, `ETag`, `nosniff`, `Content-Security-Policy`, `Content-Disposition: inline`); `304` khi `If-None-Match` khớp; `HEAD` như `GET` không thân; `POST`, `PUT`, `DELETE`, `PATCH` `405`; tệp mất `500 IMAGE_FILE_MISSING`; ảnh vừa thay trả ảnh mới ngay ở service (`ETag` mới); ảnh vừa xóa trả `404`; quán `REJECTED` có ảnh được duyệt lại thì ảnh hiện; không gọi Redis (đường ảnh không đệm); phản hồi không chứa khóa tệp ở thân lỗi
- [ ] T048 [US4] Viết test `<test>/publicview/RestaurantMediaInvalidationTest.java` kế thừa `PublicWriteTestBase`, theo mẫu `CacheInvalidationTest` (D73, FR-014, đỏ trước), phần **W18 đến W21**: mỗi điểm một test `w18SetLogo`, `w19ClearLogo`, `w20SetCover`, `w21ClearCover`; mỗi test kiểm bốn việc: (1) đặt tay `restaurant:detail::{id}` và `restaurant:menu::{id}` bằng `primeByHand`, (2) thao tác thành công `200` thì cả hai khóa biến mất, `restaurant:gen::{id}` tăng đúng 1, (3) lần đọc công khai kế tiếp `GET /restaurants/{id}` thấy cờ mới ngay (SC-005), (4) các ca **không** được xóa: `400`, `413`, `404`, `409 STALE_VERSION`, `409 RESTAURANT_LOCKED`, xóa ảnh chưa có (W19, W21), rollback (ép bằng spy như T044): cả hai khóa còn nguyên, `gen` không đổi; thao tác chỉ xóa đệm **sau** commit (khóa còn tới khi commit); W22 và W23 do T068 thêm
- [ ] T049 Chạy `.\mvnw -pl restaurant-service test -Dtest="RestaurantImage*Test,RestaurantMedia*Test,ConcurrentRestaurantMediaTest,OwnerRestaurantImageServingTest,PublicRestaurantImageTest"` và **ghi nhận mọi test đỏ** (thiếu mã; lỗi biên dịch vì chưa có lớp cũng là đỏ). Đây là bước "thấy đỏ", chưa sửa mã

### Implementation for User Story 1

- [ ] T050 [P] [US1] Tạo `<main>/restaurant/RestaurantImageForm.java` (D66, D68, C3): lớp biểu mẫu `multipart/form-data` cho M1 và M4: phần `version` (chuỗi, chữ số, 1 đến 18 ký tự, thông điệp "Thiếu số phiên bản hoặc không hợp lệ" tại `version`), phần `image` (`MultipartFile`; thiếu hoặc rỗng: "Thiếu ảnh" và "Ảnh không được rỗng" tại `image`); gom mọi lỗi `400` thành một phản hồi như `EditDishForm.validateFields`; dùng `DishForm.checkSize` (`413`, "Ảnh vượt quá 5 MiB") và `DishForm.detectType` (loại theo nội dung thật, `Content-Type` mâu thuẫn bị từ chối, octet-stream coi như không khai báo, lỗi "Ảnh phải là JPEG hoặc PNG") đã `public` ở T010; không lưu và không ghi log tên tệp gốc; không kiểm kích thước điểm ảnh (C1)
- [ ] T051 [P] [US1] Tạo `<main>/restaurant/RestaurantImageService.java` (D69): `serve(String key, long restaurantId, DishImageService.Mode mode, String ifNoneMatch)` tiêu đề y hệt `DishImageService.serve` (dùng `contentTypeOf`, `matches` đã `public`): `Mode.PRIVATE` `private, no-cache`, `Mode.PUBLIC` `public, max-age=60`, `ETag` `"<khóa tệp>"`, `Content-Disposition: inline`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`; mở luồng trước khi trả phản hồi; tệp mất khỏi `RestaurantImageStorage` thì `500 IMAGE_FILE_MISSING` ("Không đọc được ảnh quán"), log ghi mã quán, **không** ghi khóa
- [ ] T052 [US1] Tạo `<main>/restaurant/RestaurantMediaWriter.java` phần ảnh (D66, D73; **W18 đến W21**): bốn hàm công khai `setLogo`, `clearLogo`, `setCover`, `clearCover`, mỗi hàm một giao dịch; thứ tự trong giao dịch đúng như research D66: (đặt ảnh) đăng ký xóa tệp mới nếu giao dịch không commit **trước mọi thao tác DB** (`TransactionSynchronization.afterCompletion` khác commit thì `RestaurantImageStorage.delete`) → `findByOwnerIdForUpdate` (`404 RESTAURANT_NOT_FOUND`) → so `version` (`409 STALE_VERSION`, **trước** trạng thái) → `PENDING` thì `409 RESTAURANT_LOCKED` → (xóa ảnh) ảnh đó chưa có thì **trả hồ sơ hiện tại, không ghi, không xóa đệm, không tăng `version`** → đặt hoặc xóa khóa, `markUpdated(laterThan(...))`, `saveAndFlush` → `cacheInvalidator.invalidateAfterCommit(restaurantId)` **một lần ngay trong từng hàm**, sau `saveAndFlush` và sau nhánh trả sớm (không đặt lời gọi ở hàm dùng chung, để từng điểm đột biến riêng được) → đăng ký xóa tệp cũ ở `afterCommit` (lỗi chỉ `log.warn` không ghi khóa) → đọc lại bằng `findById` và trả `RestaurantView`. Phần dùng chung (khóa dòng, so `version`, kiểm `PENDING`, đăng ký xóa tệp) nằm ở hàm riêng tư. Không ghi outbox
- [ ] T053 [US1] Tạo `<main>/restaurant/MerchantRestaurantMediaService.java` phần ảnh (D66): `setImage(ownerId, slot, form)`: kiểm biểu mẫu (`400`, `413`) → đọc **không khóa** quán của chủ (chưa có quán `404`, để không ghi tệp vô ích) → `RestaurantImageStorage.store` (ngoài giao dịch) → gọi `RestaurantMediaWriter`; mọi `RuntimeException` sau khi tệp đã ghi thì xóa tệp mới rồi ném lại; `clearImage(ownerId, slot, versionParam)`: kiểm `version` (số nguyên không âm vừa 64 bit, "Thiếu số phiên bản hoặc không hợp lệ") rồi gọi writer; `viewImage(ownerId, slot, ifNoneMatch)`: `404` theo thông điệp ở contracts mục 4, dùng `RestaurantImageService` chế độ riêng tư; không bao giờ ghi log khóa tệp
- [ ] T054 [US1] Tạo `<main>/restaurant/MerchantRestaurantMediaController.java` phần ảnh (D63, D64, [contracts/merchant-media-api.md](contracts/merchant-media-api.md) mục 0 đến 4): `PUT /restaurants/me/logo`, `PUT /restaurants/me/cover` (`multipart/form-data`, `200` `RestaurantView`), `DELETE /restaurants/me/logo?version=N`, `DELETE /restaurants/me/cover?version=N` (`version` thiếu, không phải số, hoặc gửi lặp thì `400` tại `version`), `GET /restaurants/me/logo`, `GET /restaurants/me/cover` (byte ảnh, `304`, `HEAD`); đường dưới `/restaurants/me/**` nên `RoleInterceptor` đòi `MERCHANT` **không phải sửa**; nếu T041 cho thấy Spring lấy phần đầu khi có hai phần `image` thì đếm số phần `image` của `MultipartHttpServletRequest` và trả `400` tại `image`
- [ ] T055 [P] [US1] Sửa `<main>/publicview/PublicRestaurantQuery.java` (thêm hàm `imageKey(long id, ImageSlot slot)`; sau T032 vì cùng tệp) và tạo `<main>/publicview/PublicRestaurantImageController.java` (D69, [contracts/public-image-api.md](contracts/public-image-api.md)): `GET /restaurants/{id}/logo` và `/cover` (`HEAD` đi cùng, phương thức khác `405`); `{id}` là chữ số vừa 64 bit (như `PublicRestaurantController.restaurantId`; `007` là `7`, sai thì cùng `404`); truy vấn một câu theo khóa chính `SELECT r.logo_url FROM restaurants r WHERE r.id = :id AND r.approval_status = 'APPROVED'` (cột `cover_image_url` cho ảnh bìa), điều kiện `approval_status = 'APPROVED'` viết **hằng** trong SQL như `PublicSql.RESTAURANT_VISIBLE`, không nhận từ tham số; kết quả `NULL` hoặc không dòng đều trả cùng `404 RESTAURANT_NOT_FOUND` "Không tìm thấy ảnh quán"; điều kiện kiểm **trước** so `ETag`; dùng `RestaurantImageService` chế độ `PUBLIC`; không đệm Redis, không gọi `PublicCache`
- [ ] T056 Chạy lại các lớp test của Phase 3 (lệnh ở T049) cho **xanh**; mọi lỗi sửa trong mã Phase 3, **không** nới test; ghi các kết quả đo #1 và #2 vào T041 và T044

### Kết thúc Phase 3

- [ ] T057 Chạy `.\mvnw test` tại gốc; ghi số test vào dòng "Phase 3": không số nào nhỏ hơn Phase 2, 0 lỗi
- [ ] T058 **ĐỘT BIẾN W18** (D78, Bắt buộc): `git hash-object <main>/restaurant/RestaurantMediaWriter.java`; bỏ lời gọi `invalidateAfterCommit` ở `setLogo`; chạy `RestaurantMediaInvalidationTest`: **chỉ ca W18 đỏ**, các ca khác xanh; hoàn nguyên, kiểm mã băm, ghi Kết quả
  - Kết quả: _chưa làm_
- [ ] T059 **ĐỘT BIẾN W19** (D78, Bắt buộc): `git hash-object <main>/restaurant/RestaurantMediaWriter.java`; bỏ lời gọi `invalidateAfterCommit` ở `clearLogo`; chạy `RestaurantMediaInvalidationTest`: **chỉ ca W19 đỏ**, các ca khác xanh; hoàn nguyên, kiểm mã băm; chạy `git hash-object` trước, đang đột biến, sau hoàn nguyên; ghi ba mã vào Kết quả
  - Kết quả: _chưa làm_
- [ ] T060 **ĐỘT BIẾN W20** (D78, Bắt buộc): `git hash-object <main>/restaurant/RestaurantMediaWriter.java`; bỏ lời gọi `invalidateAfterCommit` ở `setCover`; chạy `RestaurantMediaInvalidationTest`: **chỉ ca W20 đỏ**, các ca khác xanh; hoàn nguyên, kiểm mã băm; chạy `git hash-object` trước, đang đột biến, sau hoàn nguyên; ghi ba mã vào Kết quả
  - Kết quả: _chưa làm_
- [ ] T061 **ĐỘT BIẾN W21** (D78, Bắt buộc): `git hash-object <main>/restaurant/RestaurantMediaWriter.java`; bỏ lời gọi `invalidateAfterCommit` ở `clearCover`; chạy `RestaurantMediaInvalidationTest`: **chỉ ca W21 đỏ**, các ca khác xanh; hoàn nguyên, kiểm mã băm; chạy `git hash-object` trước, đang đột biến, sau hoàn nguyên; ghi ba mã vào Kết quả
  - Kết quả: _chưa làm_
- [ ] T062 **ĐỘT BIẾN điều kiện `APPROVED` của ảnh công khai** (D78): `git hash-object <main>/publicview/PublicRestaurantQuery.java`; bỏ `approval_status = 'APPROVED'` khỏi câu truy vấn khóa ảnh; chạy `PublicRestaurantImageTest`: **phải đỏ** (ma trận trạng thái: quán `PENDING`, `REJECTED` trả `200` thay vì `404`); hoàn nguyên, kiểm mã băm, ghi Kết quả
  - Kết quả: _chưa làm_
- [ ] T063 Chốt Phase 3 (**không dừng**): đối chiếu mã băm của T058 đến T062 (với mỗi tệp: trước bằng sau hoàn nguyên); chạy lại `RestaurantMediaInvalidationTest` toàn bộ xanh; cập nhật ô đánh dấu; ghi tệp đã đổi, chỗ lệch plan; làm tiếp Phase 4

---

## Phase 4: User Story 2 - Chủ quán đặt, sửa, xóa mô tả quán (Priority: P1)

**Goal**: Đường M7 (`PUT /restaurants/me/description`) đặt, sửa, xóa mô tả; chuẩn hóa theo D74; W22 và W23.

**Independent Test**: Đặt mô tả 500 ký tự: hồ sơ trả đúng; sửa: thấy đoạn mới; gửi 501: `400` tại `description`; gửi chuỗi trống: quán về chưa có mô tả (`null`, không phải chuỗi rỗng).

**Phụ thuộc**: Phase 3 (dùng chung `RestaurantMediaWriter`, `MerchantRestaurantMediaService`, `MerchantRestaurantMediaController`).

### Tests for User Story 2 (viết trước, thấy đỏ)

- [ ] T064 [P] [US2] Viết test `<test>/restaurant/RestaurantDescriptionWriteTest.java` kế thừa `MerchantIntegrationTest` (Story 2 kịch bản 1 đến 5, FR-003, D65, D74, đỏ trước; **đo việc chưa đo #3**): đặt mô tả hợp lệ `200`, `description` đúng, `version` cộng đúng 1, `approvalStatus` không đổi, không dòng outbox, không vào hàng chờ Admin; sửa: thay mô tả cũ; **xóa**: chuỗi rỗng, `"   "`, `"\n\n"` đều `200`, cột `description` là `NULL` (kiểm bằng SQL, không phải chuỗi rỗng) và phản hồi `description: null`; gửi **đúng mô tả đang có** (kể cả cả hai trống): `200`, `version` **không đổi**, `TableDump` không đổi; `"a\r\nb"` lưu `"a\nb"`; `" abc "` lưu `"abc"`; 500 ký tự nhận, 501 `400` tại `description` ("Mô tả tối đa 500 ký tự"); 500 emoji nhận (không `500` ở DB), 501 emoji `400`; NUL (`\u0000`), tab, `\r` đứng riêng, U+0085, U+007F `400` tại `description` ("Mô tả không được chứa ký tự điều khiển (kể cả tab)") **không** `500`, quán không đổi; `<script>`, `&amp;`, `<`, `&` lưu và trả nguyên văn; `description` **vắng**, `null`, số (`123`), mảng, đối tượng `400` tại `description` ("Thiếu mô tả; gửi chuỗi rỗng để xóa"); thân thiếu hoặc không phải JSON `400` (không phải `415`); `version` thiếu hoặc sai `400` tại `version`; `version` và `description` cùng sai: một phản hồi gom hai lỗi; **chuỗi JSON có lone surrogate** (`"\ud800"`): ghi kết quả đo (không được `500`; nếu `500` thì thêm kiểm ghép cặp surrogate vào `InputNormalizer.restaurantDescription` và T004, ghi vào Kết quả và báo ở T107); mô tả vẫn đúng sau khi đọc lại từ `GET /restaurants/me`
  - Kết quả đo #3: _chưa làm_
- [ ] T065 [US2] Mở rộng `<test>/restaurant/RestaurantMediaStateMatrixTest.java` (T042) thêm **sáu ca mô tả**: ma trận `PENDING`, `REJECTED`, `APPROVED` × (đặt hoặc sửa mô tả, xóa mô tả) = 6 ca, tổng 18 ca; `PENDING` `409 RESTAURANT_LOCKED` kể cả khi mô tả y hệt hoặc xóa cái chưa có; `STALE_VERSION` trước `RESTAURANT_LOCKED`; mô tả y hệt ở quán `APPROVED` không tăng `version`
- [ ] T066 [US2] Mở rộng `<test>/restaurant/RestaurantMediaOwnershipTest.java` (T043) cho M7: không mã quán trong đường dẫn hay thân; chủ quán B không đụng quán A; `401`, `403`, chưa có quán `404`; `GET` tới `/restaurants/me/description` `405`
- [ ] T067 [US2] Mở rộng `<test>/restaurant/ConcurrentRestaurantMediaTest.java` (T045): đặt logo song song với sửa mô tả cùng `version`: đúng một thành công, một `409 STALE_VERSION`, không mất cập nhật; hai tab cùng sửa mô tả: đúng một thành công, mô tả cuối là của yêu cầu thắng
- [ ] T068 [US4] Mở rộng `<test>/publicview/RestaurantMediaInvalidationTest.java` (T048) thêm **W22** (`w22SetDescription`: đặt hoặc sửa mô tả mới) và **W23** (`w23ClearDescription`: xóa mô tả có sẵn), cùng bốn việc kiểm như T048; ca **không** xóa đệm thêm: gửi đúng mô tả đang có (W22), xóa mô tả khi chưa có (W23), mô tả có ký tự điều khiển, quá 500
- [ ] T069 Chạy `.\mvnw -pl restaurant-service test -Dtest="RestaurantDescription*Test,RestaurantMedia*Test,ConcurrentRestaurantMediaTest"` và ghi nhận các test đỏ (bước "thấy đỏ")

### Implementation for User Story 2

- [ ] T070 [P] [US2] Tạo `<main>/restaurant/RestaurantDescriptionRequest.java` (D65): bản ghi thân JSON `{version, description}` bằng `JsonNode` như `JsonValues` của 004 (`version` số nguyên không âm, `description` phải `isString()`; vắng, `null`, số, mảng, đối tượng đều lỗi tại `description` "Thiếu mô tả; gửi chuỗi rỗng để xóa"); thân thiếu hoặc không phải JSON đối tượng `400` như `OperatingStatusRequest` (không khai báo `consumes`, `@RequestBody(required = false)`)
- [ ] T071 [US2] Thêm vào `<main>/restaurant/RestaurantMediaWriter.java` (sau T052; **W22 và W23**): hai hàm công khai `setDescription` và `clearDescription`, mỗi hàm một giao dịch và **một lời gọi `invalidateAfterCommit` riêng** đặt sau `saveAndFlush`: thứ tự khóa dòng (`404`) → `version` (`409`) → `PENDING` (`409`) → mô tả đã chuẩn hóa **bằng** giá trị đang lưu (kể cả cả hai `null`) thì trả hồ sơ hiện tại **không ghi, không xóa đệm, không tăng `version`** → ghi, `markUpdated`, `saveAndFlush`, xóa đệm → đọc lại bằng `findById`
- [ ] T072 [US2] Thêm vào `<main>/restaurant/MerchantRestaurantMediaService.java`: `setDescription(ownerId, request)`: kiểm `version` và kiểu `description` (`400`), gọi `InputNormalizer.restaurantDescription` (`400` tại `description` nếu có lỗi), rồi gọi `setDescription` nếu giá trị khác `null` hoặc `clearDescription` nếu `null`; không log nội dung mô tả
- [ ] T073 [US2] Thêm vào `<main>/restaurant/MerchantRestaurantMediaController.java`: `PUT /restaurants/me/description` (JSON, `200` `RestaurantView`) theo [contracts/merchant-media-api.md](contracts/merchant-media-api.md) mục 5; `GET` và phương thức khác `405`
- [ ] T074 Chạy lại các lớp test của Phase 4 (lệnh ở T069) cho **xanh**; ghi kết quả đo #3 vào T064

### Kết thúc Phase 4

- [ ] T075 Chạy `.\mvnw test` tại gốc; ghi số test vào dòng "Phase 4": không số nào nhỏ hơn Phase 3, 0 lỗi
- [ ] T076 **ĐỘT BIẾN W22** (D78, Bắt buộc): `git hash-object <main>/restaurant/RestaurantMediaWriter.java`; bỏ lời gọi `invalidateAfterCommit` ở `setDescription`; chạy `RestaurantMediaInvalidationTest`: **chỉ ca W22 đỏ**; hoàn nguyên, kiểm mã băm, ghi Kết quả
  - Kết quả: _chưa làm_
- [ ] T077 **ĐỘT BIẾN W23** (D78, Bắt buộc): `git hash-object <main>/restaurant/RestaurantMediaWriter.java`; bỏ lời gọi `invalidateAfterCommit` ở `clearDescription`; chạy `RestaurantMediaInvalidationTest`: **chỉ ca W23 đỏ**, các ca khác xanh; hoàn nguyên, kiểm mã băm; chạy `git hash-object` trước, đang đột biến, sau hoàn nguyên; ghi ba mã vào Kết quả
  - Kết quả: _chưa làm_
- [ ] T078 Chốt Phase 4 (**không dừng**): đối chiếu mã băm T076 và T077; chạy lại `RestaurantMediaInvalidationTest` toàn bộ (W18 đến W23) xanh; cập nhật ô đánh dấu; làm tiếp Phase 5

---

## Phase 5: User Story 3 và 4 - Khách thấy ảnh và mô tả; đệm tươi, Redis dừng, đồng thời (Priority: P1 và P2)

**Goal**: Chứng minh đầu-cuối phía khách (ma trận hiển thị, quán chưa có ảnh vẫn bình thường) và bảo đảm đệm (tươi ngay, Redis dừng, đồng thời, bản cũ). Phase này **không có mã mới** (mã ở Phase 2 đến 4); test có thể xanh ngay. Test đỏ nghĩa là mã Phase 2 đến 4 có lỗi: sửa mã, ghi vào Kết quả.

**Independent Test (US3)**: Không đăng nhập: danh sách và chi tiết trả cờ và mô tả đúng; xin ảnh nhận đúng ảnh với quán `APPROVED` có ảnh, `404` cùng thân với mọi trường hợp khác. **(US4)**: nạp đệm, đổi bằng từng thao tác, đọc lại thấy ngay.

**Phụ thuộc**: Phase 4.

### Tests

- [ ] T079 [P] [US3] Viết test `<test>/publicview/PublicRestaurantMediaVisibilityTest.java` kế thừa `PublicWriteTestBase` (Story 3 kịch bản 1 đến 6, SC-003, SC-004): quán `APPROVED` có logo, ảnh bìa, mô tả: P1 `hasLogo`, P3 đủ ba trường, hai đường ảnh trả đúng ảnh và đúng `Content-Type` **sau khi đặt qua API chủ quán** (không dựng tay); quán `APPROVED` chưa có gì: vẫn hiện ở P1 và P3 bình thường, cờ `false`, `description: null` (không phải chuỗi rỗng), hai đường ảnh `404`; quán `PENDING`, `REJECTED` (đã đặt ảnh lúc bị từ chối) không hiện ở P1, P3 trả `404`, ảnh `404` cùng thân; **vòng đời**: `REJECTED` đặt ảnh rồi gửi lại hồ sơ và Admin duyệt: ảnh hiện; quán `APPROVED` tạm ngưng nhận đơn: ảnh và cờ vẫn hiện; P1 có `q`, `cuisine`, `minPrice`, `maxPrice`: cờ đúng và thứ tự, phân trang, `totalElements` không đổi so với dữ liệu không có ảnh; P4 (thực đơn) không đổi gì trước và sau khi đặt ảnh; quét `PublicResponseAssertions.assertNoInternalFields` trên mọi phản hồi (không `phone`, khóa tệp, đường dẫn)
- [ ] T080 [P] [US4] Viết test `<test>/publicview/RestaurantMediaFreshnessTest.java` kế thừa `PublicWriteTestBase` (Story 4 kịch bản 1 và 2, SC-005): với **từng** trong sáu điểm làm mất hiệu lực W18–W23 (đặt, thay, xóa logo; đặt, thay, xóa ảnh bìa; đặt, sửa, xóa mô tả; tổng cộng chạy đủ W18 đến W23): nạp đệm bằng một lần `GET /restaurants/{id}` (khóa `restaurant:detail::{id}` có `v` 2), thực hiện thao tác qua API chủ quán, đọc lại `GET /restaurants/{id}`: thấy dữ liệu mới **ngay**; thao tác bị từ chối (`409`, `400`) hoặc không đổi gì thì lần đọc kế vẫn trúng đệm (khóa còn, `gen` không đổi); số câu SQL của lần đọc trúng đệm bằng 0
- [ ] T081 [P] [US4] Viết test `<test>/publicview/RestaurantMediaRedisDownTest.java` kế thừa `PublicWriteTestBase` (Story 4 kịch bản 4, theo mẫu D60 của 006 và `RedisDownTest`; **không** dừng Redis dev): dùng `RedisTestSupport.pause()` rồi `unpause()`: một thao tác ghi ảnh thành công khi Redis treo (`200`, tệp và cột đúng, một dòng `WARN` cho lỗi xóa đệm, không lỗi cho người gọi, thao tác không chậm quá ngưỡng của 006); một thao tác đặt mô tả cũng vậy; khi Redis trở lại, lần đọc chi tiết kế tiếp thấy dữ liệu mới (bản đệm cũ không còn vì khóa đã được xóa sau khi Redis hoạt động lại hoặc đã hết hạn; ghi cách kiểm đúng theo hành vi của `PublicCacheInvalidator` khi Redis lỗi); đọc chi tiết khi Redis treo lấy từ database và có `hasLogo` đúng
- [ ] T082 [P] [US4] Viết test `<test>/publicview/RestaurantMediaCacheConcurrencyTest.java` có `@DirtiesContext(classMode = AFTER_CLASS)`, theo mẫu `CacheConcurrencyTest` (Story 4 kịch bản 5): một lượt đọc chi tiết **chậm** (loader bị giữ) chạy đồng thời với đặt logo: sau khi cả hai xong, đệm **không** chứa bản cũ (số thế hệ làm lượt đọc chậm không nạp bản cũ); lặp cho đặt mô tả; đọc trượt đệm đồng thời không tạo bản `v` 1
- [ ] T083 Chạy `.\mvnw -pl restaurant-service test -Dtest="PublicRestaurantMediaVisibilityTest,RestaurantMediaFreshnessTest,RestaurantMediaRedisDownTest,RestaurantMediaCacheConcurrencyTest"`: cả bốn lớp xanh; lớp nào đỏ thì sửa **mã** của Phase 2 đến 4 (không nới test), ghi lại ở Kết quả của task này
  - Kết quả: _chưa làm_

### Kết thúc Phase 5

- [ ] T084 Hồi quy đầy đủ: `.\mvnw test` tại gốc; ghi số test vào dòng "Phase 5"; **mọi test cũ của 004, 005, 006 xanh** (chỉ E1 đến E6 đã sửa), 0 lỗi; liệt kê số test từng module so với mốc trước 007 (1982, 358, 174, 2)
- [ ] T085 Kiểm đột biến Phase 5: bảng "Kế hoạch kiểm đột biến" của plan **không có dòng** cho Phase 5 (chín đột biến bắt buộc đã làm ở Phase 2 đến 4); ghi "không có", không tự thêm
  - Kết quả: _chưa làm_
- [ ] T086 Chốt Phase 5 (**không dừng**): cập nhật ô đánh dấu; làm tiếp Phase 6

---

## Phase 6: Script dữ liệu mẫu, dọn, smoke

**Purpose**: Dữ liệu mẫu có ảnh giữ chỗ và mô tả cho 11 quán công khai (FR-017), script dọn biết kho con, smoke qua Gateway thật. Mọi thay đổi dữ liệu chỉ **qua API Gateway**, không ghi thẳng database hay kho.

**Phụ thuộc**: Phase 5. Quán mẫu 12 "Hải Sản Biển Xanh" (`mau.quan12@example.com`, `PENDING`) **cố ý không** có ảnh và mô tả.

- [ ] T087 [P] Sửa `scripts/seed-sample-data.ps1` (D76, FR-017): thêm bước `Sync-RestaurantMedia` chạy **sau** khi quán đã `APPROVED` và đã đặt tình trạng nhận đơn; mỗi quán công khai (quán 1 đến 11) có `Description` (1 đến 3 câu tiếng Việt, vài quán có xuống dòng `\n`, không quá 500 ký tự) và hai ảnh giữ chỗ sinh bằng `System.Drawing` cùng kiểu `New-PlaceholderImage` có sẵn (logo vuông 256×256, ảnh bìa 1200×400, nền trung tính, tên quán và chữ "Ảnh giữ chỗ", JPEG nhỏ); gọi `PUT .../restaurants/me/logo`, `/cover`, `/description` qua Gateway bằng `Invoke-Multipart` và `Get-MyRestaurant` có sẵn; **luôn đọc lại `GET /restaurants/me` để lấy `version` hiện tại** trước mỗi lần ghi; **idempotent**: so `hasLogo`, `hasCover`, `description` với mong muốn, đủ rồi thì bỏ qua, chỉ đặt cái còn thiếu hoặc mô tả khác (chạy lần hai không đổi `version`); quán `PENDING` bị bỏ qua và ghi dòng "bị khóa, cố ý không đặt"; `-WhatIf` in kế hoạch có hai cột mới `Anh` và `MoTa` cho mỗi quán và **không ghi gì**
- [ ] T088 [P] Sửa `scripts/clean-test-data.ps1` (D76): thêm vào truy vấn `select logo_url, cover_image_url from restaurants` cho quán sẽ xóa và toàn bảng (nhận diện tệp mồ côi); thêm "loại" `ảnh quán` với thư mục host `<ImagesDir>/restaurants` và liệt kê volume `restaurant_images` ở thư mục con `restaurants`; danh sách ảnh món của volume **bỏ** mục `restaurants` (một thư mục, nếu không sẽ bị coi là tệp lạ); xóa tệp ảnh quán của quán đã xóa theo cùng quy ước tên `<UUID>.<đuôi>`; **vẫn không xóa tệp mồ côi, chỉ liệt kê**; mặc định chỉ liệt kê, cần `-Apply` mới xóa
- [ ] T089 [P] Sửa `scripts/smoke-006.ps1` hàm `Find-Forbidden` (dòng 330 đến 340; D76, "Điểm cần xem lại" số 5): `description` ở **gốc** phản hồi chi tiết quán không còn là trường cấm; vẫn cấm ở danh sách, tìm món, và mọi chỗ khác trừ món trong thực đơn; không đổi gì khác
- [ ] T090 Hỏi sinh viên **một lần** (câu hỏi xin phép) cho các việc sau, ghi câu trả lời vào Kết quả: (a) `seed-sample-data.ps1 -Apply` trên stack dev đang chạy; (b) `smoke-007.ps1` chế độ host; (c) chạy lại `smoke-005.ps1` và `smoke-006.ps1` làm hồi quy; (d) `clean-test-data.ps1` ở chế độ chỉ liệt kê, và `-Apply` riêng; (e) smoke chế độ Docker (cần dựng image); (f) cờ `-WithRedisStop` (dừng Redis làm đăng nhập cả hệ thống dev ngừng); stack dev (`docker compose --profile gateway`) có đang chạy không
  - Kết quả: _chưa làm_
- [ ] T091 Tạo `scripts/smoke-007.ps1` theo mẫu `scripts/smoke-006.ps1` (D76, [quickstart.md](quickstart.md) mục 3 và 4): qua Gateway thật, tạo dữ liệu thử có tiền tố `smoke7`, kiểm 12 bước của quickstart mục 3 (đặt, thay, xóa logo; ảnh bìa; mô tả có `\r\n`; `304` bằng `ETag`; `409 STALE_VERSION`; xóa ảnh chưa có `version` không đổi; tệp `.txt` đổi đuôi `400` tại `image`; quán chờ duyệt ảnh `404` cùng thân; quán `PENDING` ghi `409 RESTAURANT_LOCKED`), hai tab song song (đúng một `200`, một `409`, còn đúng một tệp), đối chiếu kho (số tệp trong `restaurants/` khớp số cột ảnh khác `NULL`, không `.part`, chỉ khi có quyền đọc kho), đo thời gian đặt ảnh 5 MiB (mục tiêu dưới 5 giây, ghi vào `specs/007-anh-mo-ta-quan/ket-qua-smoke.md`), dọn dữ liệu thử bằng API; cờ tùy chọn **mặc định tắt** `-WithRedisStop` (dừng Redis rồi khởi động lại) và `-Docker` (kiểm thư mục `restaurants/` trong volume); mã thoát khác 0 khi có kịch bản không đạt
- [ ] T092 Kiểm cú pháp bốn script (không chạy): `[System.Management.Automation.Language.Parser]::ParseFile` trả không lỗi cho `seed-sample-data.ps1`, `clean-test-data.ps1`, `smoke-006.ps1`, `smoke-007.ps1`; `seed-sample-data.ps1 -WhatIf` và `clean-test-data.ps1` (không `-Apply`) chỉ chạy khi T090 cho phép và stack đang chạy
- [ ] T093 (**chỉ khi T090 cho phép**) Chạy `scripts/seed-sample-data.ps1 -WhatIf` rồi `-Apply` rồi lần hai (kỳ vọng: lần hai không đổi `version`); kiểm: `GET /restaurants?size=100` có 11 quán `hasLogo: true`; mỗi quán công khai `GET /restaurants/{id}` có `hasCover: true` và `description` khác `null`; quán 12 không có ảnh và mô tả, ảnh công khai `404`. Chạy `scripts/smoke-007.ps1` chế độ host, ghi kết quả (số kịch bản, đạt, không đạt, thời gian đặt ảnh 5 MiB = **đo việc chưa đo #5**) vào `specs/007-anh-mo-ta-quan/ket-qua-smoke.md`; kịch bản không đạt thì sửa mã hoặc script rồi chạy lại, không nới kịch bản
  - Kết quả: _chưa làm_
- [ ] T094 (**chỉ khi T090 cho phép**) Chạy lại `scripts/smoke-005.ps1` và `scripts/smoke-006.ps1` chế độ host (hồi quy; `smoke-005` đọc kho không đệ quy nên thư mục con `restaurants/` không ảnh hưởng, `smoke-006` dùng `Find-Forbidden` đã sửa ở T089); ghi số kịch bản đạt vào `ket-qua-smoke.md`
  - Kết quả: _chưa làm_
- [ ] T095 (**chỉ khi T090 cho phép**) Chạy `scripts/clean-test-data.ps1` **không** `-Apply`: nhận ra kho con `restaurants/` (host và volume), không coi `restaurants` là tệp ảnh món lạ, liệt kê tệp mồ côi nếu có; sau khi smoke xong không còn tệp thuộc quán thử; `-Apply` chỉ chạy khi sinh viên đồng ý riêng
  - Kết quả: _chưa làm_
- [ ] T096 (**chỉ khi T090 cho phép chế độ Docker**) Chạy `scripts/smoke-007.ps1 -Docker`: thư mục `/data/restaurant-images/restaurants` tự được tạo trong volume và ghi ảnh được (**đo việc chưa đo #4**); nếu không tạo được (quyền thư mục `/data` ở `Dockerfile` của `restaurant-service`) thì báo sinh viên, **không** tự đổi `Dockerfile` hay `docker-compose.yml`; ghi kết quả vào `ket-qua-smoke.md`. Cờ `-WithRedisStop` chỉ chạy khi T090 (f) cho phép
  - Kết quả: _chưa làm_
- [ ] T097 Chốt Phase 6 (**không dừng**): ghi tệp script đã tạo và đổi, các việc **không chạy vì chưa được phép** (nếu có) để báo cáo ở T107; chạy `.\mvnw test` lần cuối nếu có đổi mã trong Phase này; cập nhật ô đánh dấu; làm tiếp Phase 7

---

## Phase 7: Tài liệu (D79, đã điều chỉnh: không đổi số)

**Purpose**: Đóng tính năng ở tài liệu. Tài liệu viết bằng tiếng Việt. **Không** đổi "007" thành "008" hay "008" thành "009".

**Phụ thuộc**: Phase 6 (số liệu thật từ T084 và smoke).

- [ ] T098 [P] Cập nhật `docs/tien-do-thiet-ke-csdl.md` (D79): thêm **mục 17** "Tính năng 007-anh-mo-ta-quan" theo mẫu mục 13 đến 16 (17.1 Đã làm: ánh xạ ba cột không `V4`, bảy đường chủ quán, hai đường ảnh công khai, kho `restaurants/`, trường mới ở P1 và P3, phong bì `v` 2, W18 đến W23, script, số test thật từ T084 và kết quả smoke thật từ T093 đến T096 (hoặc ghi "chưa chạy" nếu sinh viên không cho phép); 17.2 Quyết định mới D62 đến D79 kèm điều chỉnh của sinh viên (D78 chỉ 9 đột biến, D79 không đổi số); 17.3 Hạn chế đã biết: dọn tệp cũ lỗi để mồ côi, Redis cũ và mới dùng chung `v`, mỗi lần ghi xóa cả đệm thực đơn, P2 không có cờ logo, chỉ nhóm `Cc` bị loại ở mô tả, ảnh chỉ kiểm dấu hiệu đầu tệp; 17.4 Việc kế tiếp); sửa **16.4** (dòng "tính năng ảnh quán chưa đặt số" và các dòng gọi giao diện khách là "007") thành cách gọi không số
- [ ] T099 [P] Cập nhật `docs/quyet-dinh-con-treo.md` (D79): đóng phần **ảnh quán và mô tả quán** của QĐ9 (mục 5) với kết luận đã làm ở tính năng 007 (JPEG và PNG, 5 MiB, không kiểm điểm ảnh, không Admin duyệt lại, mô tả 500 ký tự); **giờ mở cửa vẫn để sau**; sửa dòng 249 ("sau 006 và trước giao diện khách 007", "Chưa đặt số") thành cách gọi không số
- [ ] T100 [P] Cập nhật `specs/001-nen-tang-he-thong/contracts/gateway-http.md`: thêm đoạn **"Bổ sung ở tính năng 007 (ảnh quán)"** sau đoạn 006 theo [contracts/gateway-delta.md](contracts/gateway-delta.md) mục 3 (hai mẫu công khai, hai route, `RequestSize` 6MB, không đổi `role-rules`); sửa **cảnh báo** dòng 85 (từ "bốn đường trên chỉ có `GET`" thành sáu đường công khai của restaurant-service, gồm hai đường ảnh quán, chỉ `GET` và `HEAD`, phương thức khác `405`, không đường ghi nào trùng mẫu); bảng giới hạn mục 5: `RequestSize` `6MB` dùng bởi hai route (ảnh món 005, ảnh quán 007)
- [ ] T101 Sửa số hiệu giao diện ở mọi tài liệu (D79 đã điều chỉnh; **không** đổi số, chuyển sang cách gọi không số): chạy `Grep` tìm "007" và "008" đứng cạnh chữ "giao diện" ở `docs/`, `README.md`, `CLAUDE.md`, `specs/001` đến `specs/006` và `specs/007` (**trừ** `specs/007-anh-mo-ta-quan/spec.md`, chỉ T002 được sửa tệp này, và `docs/cat-giam-pham-vi.md` là đề xuất chưa xác nhận, **không đụng**); sửa từng chỗ thành "giao diện khách" hoặc "giao diện chủ quán và Admin" (đã thấy ở `docs/quyet-dinh-con-treo.md` dòng 249, `docs/tien-do-thiet-ke-csdl.md` dòng 733 và 734, `specs/006-khach-xem-quan/spec.md` dòng 37 và 298; chỗ nào đã sửa ở T098, T099 thì bỏ qua); sửa cho khớp các tệp của chính 007: `plan.md` (hàng D79 của bảng Quyết định, mục "Việc tài liệu" số 3, "Điểm cần xem lại" số 6, câu "(giao diện 008, 009)" nếu có), `research.md` (D79, "giao diện chủ quán (009)" nếu có), `data-model.md` dòng 120 ("giao diện 008, 009"), `contracts/public-api-delta.md` ("giao diện khách (008)" nếu có), `checklists/requirements.md` dòng 35. Ghi danh sách chỗ đã sửa vào Kết quả. Còn lại ở `spec.md` dòng 29 (còn "(009)"), dòng 94 (còn "giao diện khách (008)") và dòng 200 (còn "008" và "009") **không sửa** theo giới hạn của sinh viên (spec.md chỉ được sửa ba dòng của T002); báo ở T107
  - Kết quả: _chưa làm_
- [ ] T102 [P] Cập nhật `specs/006-khach-xem-quan/contracts/public-api.md`: thêm đoạn "Bổ sung ở 007" trỏ tới [contracts/public-api-delta.md](contracts/public-api-delta.md) (P1 thêm `hasLogo`; P3 thêm `hasLogo`, `hasCover`, `description`; P2, P4 không đổi; phong bì chi tiết quán `v` 2); sửa mục 6: `description` **của quán** không còn nằm trong danh sách "không bao giờ xuất hiện" ở P3 (vẫn không có ở P1, P2, P4), thêm `logoKey`, `coverKey`, `logo_url`, `cover_image_url`, `logoUrl`, `coverImageUrl` vào danh sách
- [ ] T103 Kiểm không đổi ngoài phạm vi (D79 "docs/phien-ban-cong-nghe.md không đổi"): `git status --short` và `git diff --stat` chỉ hiện tệp của 007 và tài liệu ở T098 đến T102; **không** `pom.xml`, **không** `database/restaurant-service/V*.sql`, **không** `docs/phien-ban-cong-nghe.md`, **không** `docker-compose.yml`, **không** `RoleInterceptor`, `ErrorCode`, `role-rules`; không tệp mới trong `database/`; ghi kết quả
  - Kết quả: _chưa làm_
- [ ] T104 Chốt Phase 7 (**không dừng**): cập nhật ô đánh dấu; chạy `.\mvnw test` tại gốc lần cuối, ghi số test vào dòng "Phase 7" của bảng; làm tiếp Phase 8

---

## Phase 8: Hai việc tách riêng (bỏ được nếu trễ)

**Purpose**: Hai task dưới đây **độc lập, không chặn** nhau và không chặn T107. Bỏ một hoặc cả hai thì ghi "bỏ (sinh viên quyết định)" vào Kết quả và đi thẳng tới T107.

- [ ] T105 **Hội tụ một vòng (tách riêng, bỏ được)**: chạy `/speckit-converge` đúng **một** vòng; việc còn thiếu được thêm thành task mới ở cuối tệp này (mục "Phase 8b" do lệnh tạo); làm các task đó (chỉ việc nhỏ, không tính năng mới); **không** chạy vòng hai; gặp việc lớn hoặc đổi spec thì ghi vào báo cáo T107 và hỏi, không tự làm
  - Kết quả: _chưa làm_
- [ ] T106 **`specs/007-anh-mo-ta-quan/giai-thich-kiem-thu.md` bản ngắn (tách riêng, bỏ được)**: một đến hai trang, tiếng Việt, theo ý của `specs/006-khach-xem-quan/giai-thich-kiem-thu.md` nhưng ngắn: (1) số liệu chính (tổng test và từng module sau 007, số lớp test mới, 9 đột biến cả 9 làm test đỏ, kết quả smoke thật); (2) bảng truy vết ngắn FR, SC chính sang lớp test; (3) bốn điều khó bảo vệ nhất (ghi tệp rồi DB và dọn tệp; `STALE_VERSION` trước `RESTAURANT_LOCKED` và nhánh "không đổi gì"; phong bì `v` theo loại khóa; ảnh công khai cùng một `404`); (4) chỗ **chưa kiểm** (đúng như Kết quả đo ở T041, T044, T064, T016, T093, T096, ghi "chưa kiểm" nếu không có bằng chứng). Mọi tên lớp, phương thức, con số lấy từ tệp thật hoặc Kết quả trong tệp này, **không bịa**
  - Kết quả: _chưa làm_

- [ ] T107 **ĐIỂM DỪNG CUỐI (sau hội tụ và tài liệu)**: (a) chạy `.\mvnw test` tại gốc và ghi số test thật vào dòng cuối của bảng "Số test theo Phase": không số nào nhỏ hơn mốc 1982, 358, 174, 2, 0 lỗi; (b) với **từng tệp bị đột biến** (`RestaurantMediaWriter.java`, `PublicCacheKeys.java` hoặc tệp giữ phiên bản, `PublicRestaurantQuery.java`, `api-gateway/src/test/resources/application-test.yml`) đối chiếu các dòng "Kết quả" của chín đột biến: mã `git hash-object` ghi **trước** bằng mã **sau hoàn nguyên**, thiếu hoặc lệch mã thì chưa xong; (c) `git status --short` chỉ hiện tệp của 007, **không** `V4`, `pom.xml`; **không commit, không `git add`**; (d) cập nhật ô đánh dấu trong tệp này; (e) báo cáo cho sinh viên bằng tiếng Việt: số test từng module, bảng chín đột biến (đỏ hay không, mã băm), kết quả smoke (hoặc "chưa chạy vì chưa được phép"), kết quả sáu việc chưa đo, tệp đã tạo và đổi, chỗ lệch plan, việc ở Phase 8 đã làm hay bỏ, và các chỗ còn tồn đọng: `spec.md` dòng 29, 94, 200 còn ghi số hiệu giao diện "(009)", "(008)", "008 và 009" (ngoài ba dòng T002 được sửa), `docs/cat-giam-pham-vi.md` (đề xuất chưa xác nhận) đặt 008 là đơn hàng; nhắc thêm: FR-016 và SC-007 lệch spec có chủ đích: Gateway cho qua mọi phương thức ở hai đường ảnh công khai, service trả 405; hạn chế đã biết từ 006; **không làm gì thêm khi chưa được duyệt**

---

## Số test theo Phase

Ghi bằng số thật sau mỗi `.\mvnw test` (T001, T012, T036, T057, T075, T084, T104). Không số nào được nhỏ hơn dòng trước.

| Mốc | restaurant-service | api-gateway | identity-service | discovery-server |
|-----|--------------------|-------------|------------------|------------------|
| Mốc sau 006 (2026-12-04) | 1982 | 358 | 174 | 2 |
| Mốc trước 007 (T001) | 1982 | 358 | 174 | 2 |
| Phase 1 | 2097 | 358 | 174 | 2 |
| Phase 2 | | | | |
| Phase 3 | | | | |
| Phase 4 | | | | |
| Phase 5 | | | | |
| Phase 7 | | | | |

---

## Dependencies & Execution Order

### Thứ tự Phase

Phase 1 → **dừng duyệt (T014)** → 2 → 3 (US1) → 4 (US2) → 5 (US3, US4) → 6 → 7 → 8 → **dừng duyệt cuối (T107)**.

- Phase 2 cần Phase 1 (ánh xạ, kho ảnh). Phase 3 cần Phase 2 (`RestaurantView`, Gateway, phong bì `v` 2).
- US1 cần ba trường của `Restaurant` và `RestaurantImageStorage` (Phase 1).
- US2 cần `RestaurantMediaWriter` và controller của Phase 3 (cùng tệp, làm tuần tự).
- US4 (W18 đến W21) **xong cùng Phase 3**; W22 và W23 xong cùng Phase 4: đệm không bao giờ tồn tại mà không bị xóa ở thao tác ghi tương ứng.
- Phase 5 không có mã mới, chỉ test và hồi quy. Phase 6 cần mã xong (script gọi API thật). Phase 7 cần số liệu thật. Phase 8 là cuối cùng và bỏ được.
- Chỉ **hai** điểm dừng chờ sinh viên duyệt: T014 và T107. Các câu hỏi xin phép (T090) và điều kiện dừng bất thường (test cũ cần sửa ngoài E1 đến E6, số test giảm, đột biến không làm đỏ mà không bổ sung được test) là việc khác, không phải điểm dừng duyệt.

### Phụ thuộc giữa tệp (không [P] khi cùng tệp)

- `<main>/publicview/PublicRestaurantQuery.java`: T031 → T032 → T055 (tuần tự); đột biến T062 sửa tệp này.
- `<main>/restaurant/RestaurantMediaWriter.java`: T052 (W18 đến W21) → T071 (W22, W23); đột biến T058 đến T061 rồi T076, T077 sửa tệp này, **không chạy song song**.
- `<main>/restaurant/MerchantRestaurantMediaService.java` và `MerchantRestaurantMediaController.java`: T053, T054 → T072, T073.
- `<test>/restaurant/RestaurantMediaStateMatrixTest.java`: T042 → T065. `RestaurantMediaOwnershipTest.java`: T043 → T066. `ConcurrentRestaurantMediaTest.java`: T045 → T067. `RestaurantMediaInvalidationTest.java`: T048 → T068.
- `<test>/restaurant/ViewMyRestaurantTest.java`: T021 → T022. `api-gateway/.../application-test.yml`: T033 trước đột biến T038. `api-gateway/.../application.yml`: T034.
- `scripts/smoke-007.ps1` sau `seed-sample-data.ps1` (T087) để kiểm 11 quán mẫu; T093 đến T096 tuần tự.

## Parallel Example

```text
Phase 1: T004, T005, T006 (ba tệp test) song song; rồi T007, T008, T009 song song (khác tệp); T003 sau T008; T010 độc lập.
Phase 2: T015, T016, T017, T018 và T025 đến T028 (test mới, Gateway) song song; sửa E1 đến E6 (T019 đến T024) tuần tự theo tệp; T029, T030 song song; T031 → T032; T033 → T034.
Phase 3: T040 đến T048 (chín tệp test) song song; T050, T051 song song; T052 → T053 → T054; T055 song song với T052 (khác tệp nhưng sau T032).
Phase 4: T064 song song với T070; T065 đến T068 tuần tự theo tệp.
Phase 5: T079, T080, T081, T082 song song.
Phase 6: T087, T088, T089 song song; T091 sau T087.
Phase 7: T098, T099, T100, T102 song song; T101 sau T098 và T099; T103 cuối.
```

## Implementation Strategy

- **MVP**: Phase 1, 2, 3 (US1): chủ quán đặt và xem ảnh, khách xin được ảnh công khai, cờ ở danh sách và chi tiết, đệm đúng cho W18 đến W21.
- **Lát cắt kế tiếp**: Phase 4 (US2 mô tả), rồi Phase 5 (chứng minh phía khách và đệm).
- Rồi script, tài liệu, và hai việc bỏ được.
- Mỗi Phase kết thúc bằng: chạy toàn bộ test, kiểm đột biến của Phase (nếu có), ghi số test và mã băm. **Dừng chờ duyệt chỉ ở T014 và T107.**
- Dừng bất thường và hỏi khi: test đỏ không rõ nguyên nhân, số test giảm, đột biến không làm đỏ mà không bổ sung được test, cần sửa test cũ ngoài E1 đến E6, hoặc cần đổi quy tắc của 004, 005, 006 hay spec.

## Notes

- Không viết mã ngoài danh sách task. Phát hiện việc thiếu thì dùng `/speckit-converge` (T105) hoặc hỏi, không tự thêm.
- Số dòng trong các task là vị trí ngày 2026-12-07; lệch sau khi sửa thì tìm theo tên phương thức hoặc hằng.
- Chín đột biến bắt buộc: W18 (T058), W19 (T059), W20 (T060), W21 (T061), W22 (T076), W23 (T077), `v` của đệm chi tiết (T037), điều kiện `APPROVED` của ảnh công khai (T062), mẫu `{id:[0-9]+}` (T038).

## Bảng truy vết rút gọn (yêu cầu sang task)

| Yêu cầu | Task chính |
|---------|-----------|
| FR-001, FR-002, FR-004, FR-005 (ảnh) | T008, T040, T041, T044, T050 đến T054 |
| FR-003 (mô tả) | T004, T009, T064, T070 đến T073 |
| FR-006, FR-007 (trạng thái, phiên bản, "không đổi gì") | T042, T065, T052, T071 |
| FR-008 (không outbox, không đổi trạng thái duyệt) | T040, T064, T103 |
| FR-009 (hồ sơ của mình, xem ảnh của mình) | T017, T029, T046, T054 |
| FR-010, FR-011 (phản hồi công khai chỉ thêm trường) | T018, T031, T032, T079 |
| FR-012 (đường ảnh công khai) | T047, T055 |
| FR-013, FR-016 (Gateway) | T026 đến T028, T033, T034, T100 |
| FR-014 (W18 đến W23) | T048, T068, T080, T058 đến T061, T076, T077 |
| FR-015 (phong bì `v`) | T015, T016, T030, T037 |
| FR-017 (dữ liệu mẫu) | T087, T093 |
| FR-018, FR-019 (kiểm thử, không `V4`) | T006, T084, T103 |
| SC-001, SC-002 | T040, T041, T093 |
| SC-003, SC-004 | T047, T079 |
| SC-005 | T048, T068, T080, đột biến |
| SC-006 | T045, T067, T093 |
| SC-007 | T027, T028 |
| SC-008 | T079, T093 |
