# Giải thích kiểm thử của tính năng 006-khach-xem-quan

Tài liệu này giúp sinh viên trình bày và bảo vệ phần kiểm thử của 006. Mọi tên lớp, tên phương thức và kết quả dưới đây đều lấy từ tệp thật trong kho mã:

- `spec.md`, `tasks.md` (các dòng "Kết quả");
- các lớp test trong `restaurant-service/src/test` và `api-gateway/src/test`;
- `ket-qua-smoke.md` và `ket-qua-smoke-docker.md`.

Chỗ nào không có bằng chứng thì ghi "chưa kiểm".

Số liệu chính:

- `.\mvnw test` ngày 2026-12-04: **2516 test, 0 lỗi**. Gồm `restaurant-service` 1982 (1570 trước 006), `api-gateway` 358 (300 trước 006), `identity-service` 174, `discovery-server` 2.
- Smoke qua Gateway thật:
  - máy host, lượt 6: 226 kịch bản, 225 đạt, 1 không kiểm được;
  - máy host, lượt 5 (có ca dừng Redis): 188 kịch bản, 187 đạt, 1 không kiểm được;
  - Docker: 188 kịch bản, 187 đạt, 1 không kiểm được.
- **44 đột biến thủ công, cả 44 làm test đỏ.**

## 1. Bảng truy vết yêu cầu và test

Lớp test không ghi gói thì thuộc `restaurant-service`, gói `publicview`. Tên phương thức chỉ là ví dụ tiêu biểu, không phải danh sách đầy đủ. "Smoke" là `scripts/smoke-006.ps1` chạy qua Gateway thật.

| Mã | Test tự động (lớp: phương thức tiêu biểu) | Smoke hoặc kiểm tay |
|----|-------------------------------------------|---------------------|
| FR-001 | `PublicSearchTest`: `thePublicPathsChangeNoData`, `everyStatementOfTheSearchIsAReadOnlySelect`; gateway `PublicRestaurantRoutesTest`: `aGuestReachesThePublicPaths` | Đọc không token ở mọi khối |
| FR-002 | `PublicVisibilityMatrixTest`: `theListShowsOnlyApprovedRestaurantsOpenOrPaused`, `hiddenRestaurantsAreNotCountedOnAnyPage`, `theDetailAndMenuOfHiddenRestaurantsAreNotFoundWhateverTheirDishes`; `PublicRestaurantDetailMenuTest`: `anUnknownOrInvalidIdIsNotFound` | Quán mẫu ẩn 155 (T157) |
| FR-003 | `PublicVisibilityMatrixTest`: `theMenuShowsOnlyApprovedNotDeletedDishesOfApprovedRestaurants`, `searchingTheExactNameOfAHiddenDishFindsNothing`, `aHiddenDishInsideThePriceRangeNeverMakesARestaurantMatchOrAppearsInTheDishList` | 16 món mẫu ẩn (T157) |
| FR-004 | `PublicRestaurantListTest`: `anItemHasExactlyTheContractFields`, `theForbiddenFieldCheckReallyFails`; `PublicRestaurantDetailMenuTest`: `theDetailHasExactlyTheContractFields` | Quét trường cấm |
| FR-005 | `PublicAnonymousIdentityTest`: `anyIdentityHeadersLeaveTheListUnchanged`; gateway: `spoofedIdentityHeadersNeverReachTheService`, `aValidTokenAddsNoIdentity` | Token sai, header giả |
| FR-006 | `PublicRestaurantListTest`: `anApprovedRestaurantWithoutAnyDishIsListed`; `PublicPriceFilterTest`: `anApprovedRestaurantWithoutDishesIsListedButNeverMatchesAPriceFilter` | Story 1 |
| FR-006a | Chỉ gián tiếp: các test "đúng tập trường" và `CacheEnvelopeTest`; khả năng thêm trường về sau **chưa kiểm** (là yêu cầu thiết kế) | Không |
| FR-007 | `PublicRestaurantListTest`: `openComesFirstThenRatingThenCountThenId`, `walkingThroughThePagesShowsEveryRestaurantExactlyOnceInOrder` | OPEN trước PAUSED |
| FR-008 | `PublicRestaurantListTest`: `theDefaultSizeIsTwentyAndTheMaximumIsOneHundred`, `aPageBeyondTheDataIsEmpty`, `badPageAndSizeAreReportedTogether` | `size=101` |
| FR-009 | `cuisine/CuisineTypesTest` (của 004); `cuisine/CuisineTypeCacheTest`: `theResponseIsTheSameWithoutAnyCache` | `/cuisine-types` 12 loại |
| FR-010 | `PublicSearchTest`: `everySpellingOfTheSameKeywordGivesTheSameSetInBothLists`, `theLetterDWithStrokeIsFoundByD`, `aMisspelledOrReorderedKeywordDoesNotMatch`, `percentUnderscoreAndBackslashMatchOnlyTheirOwnText` | "bún bò", "bun bo", "BUN BO" |
| FR-010a | `SearchKeywordTest`: `theLengthMustBeTwoToOneHundredFiftyCodePoints`; `PublicSearchTest`: `theDishListNeedsAKeyword` | `q=a`, thiếu `q` |
| FR-011 | `PublicSearchTest`: `anExactNameComesBeforeAPrefixWhichComesBeforeAContains`, `withinTheSameRankDishesOfAnOpenRestaurantComeFirstThenByDishId`, `theTwoListsPageIndependentlyAndEachTotalIsItsOwn` | Không |
| FR-012 | `PublicCuisineFilterTest`: `aPrimaryOrSecondaryTypeMatchesAndEachRestaurantAppearsOnce`, `twoValuesAreRejectedEvenWhenBothAreValid`, `aTypeThatIsNoLongerInUseIsRejectedAndComesBackWhenReactivated` | `cuisine=mon-chay` |
| FR-013 | `PublicPriceFilterTest`: `aPriceEqualToEitherEndOfTheRangeIsInsideIt`, `anOpenEndedRangeAppliesOnlyTheEndThatWasGiven`, `anUnavailableDishCountsLikeAnAvailableOne` | `maxPrice=20000` so với thực đơn |
| FR-014 | `PublicPriceFilterTest`: `everyCombinationOfCuisinePriceAndKeywordEqualsTheIndependentlyComputedSet`, `withoutAKeywordOnlyTheRestaurantListIsAvailableAndItKeepsTheDefaultOrder` | Không |
| FR-015 | `PublicPriceFilterTest`: `noResultIsAnEmptyPageWithZeroTotal`; `PublicSearchTest`: `noMatchIsAnEmptyPageNotAnError` | Không |
| FR-016 | `PublicRestaurantDetailMenuTest`: `theDetailHasExactlyTheContractFields`, `aPausedRestaurantCanStillBeViewed` | Chi tiết "Phở Bát Đá Ông Tư" |
| FR-017 | `PublicRestaurantDetailMenuTest`: `categoriesAndDishesFollowDisplayOrderThenIdAndEmptyCategoriesAreHidden`, `soldOutDishesAreShownEvenWhenEveryDishIsSoldOut`, `theMenuIsNotPaged` | 10 món, 2 hết |
| FR-017a | `PublicRestaurantDetailMenuTest`: `dishesWithoutACategoryFormOneUnnamedGroupAtTheEnd`, `aRestaurantWithoutCategoriesHasOnlyTheUnnamedGroup` | "Trà Sữa Mây Chiều" |
| FR-018 | `PublicRestaurantDetailMenuTest`: `everyDishImageCanBeLoadedByIdAndTheMenuHasNoImagePath` | Ảnh món mẫu: Docker `200`; ở máy host không kiểm được |
| FR-019 | `PublicCacheTest`: `theFirstReadCreatesExactlyTheDataKeyWithATimeToLive`, `aHitReturnsTheSameBytesAsTheMiss`, `aNotFoundResultIsNotCached`, `theRestaurantListCreatesNoKey`; `PublicCacheTtlTest` | Khối Đệm |
| FR-019a | `cuisine/CuisineTypeCacheTest`: `theTimeToLiveIsAboutTwentyFourHours`, `aHitDoesNotReadTheDatabaseAndTheCacheOutlivesATableChange` | TTL `cuisine-types::all` |
| FR-020 | `CacheInvalidationTest`: `w01CreateDish` đến `w17RejectRestaurant` (17 phương thức) | 17 thao tác W01–W17 |
| FR-021 | `CacheInvalidationTest`: `noInvalidationOnRejectedOrRolledBackWrite`, `noInvalidationOnUnchangedWrite`, `noInvalidationForNonPublicWrites`; `RedisDownTest`: `everyWriteSucceedsWhileRedisHangs` | Không |
| FR-022 | `RedisDownTest`: `whileRedisHangsAReadWaitsOnceAndDoesNotRefill`, `whileRedisIsStoppedAReadDoesNotWaitAndTheServiceRecovers`; `PublicCacheTest`: `anUnreadableValueIsReplaced`. **Ngoại lệ D46 chưa kiểm** (không có test, theo plan) | Redis dừng (lượt 5, Docker) |
| FR-022a | `CacheConcurrencyTest`: `aSlowDetailReadDoesNotCacheTheOldValue`, `aSlowMenuReadRacingARealPriceChangeDoesNotCacheTheOldPrice`, `aSlowMenuReadRacingAnAdminRemovalDoesNotCacheTheRemovedDish` | **Chỉ test tự động** (quickstart mục 4) |
| FR-023 | gateway `PublicRestaurantRoutesTest`: `theOwnRestaurantPathsNeedAToken`, `aCustomerOrAnAdminOnTheOwnRestaurantPathsIs403`; `PublicRestaurantDetailMenuTest`: `otherMethodsAreNotAllowed` | `abc` → `401`, `POST` → `405` |
| FR-023a | gateway `PublicRestaurantRateLimitTest`: `aBurstOverTheCapacityIsRejected`, `aCallerWithATokenIsStillCountedByAddress` | Header `X-RateLimit-Remaining` |
| FR-024 | `PublicSearchParamsTest`: `everyBadFieldIsCollectedInTheContractOrder`; `PublicPriceFilterTest`: `everyBadFieldIsReportedInOneResponseInTheContractOrder`. Ngoại lệ `%ZZ`: xem mục 5 | Gom 6 lỗi; ký tự lạ |
| FR-025 | `FlywayMigrationTest`: `flywayAppliedV1V2AndV3Successfully` (không có V4) | Nền: `flyway_schema_history` = 1,2,3 |
| FR-026 | Toàn bộ các lớp trên (PostgreSQL và Redis thật) | Smoke máy host và Docker |
| FR-027 | **Không có test tự động** (script PowerShell) | **Chỉ kiểm tay**: T138, T147, lượt 6 |
| SC-001 | gateway `PublicRestaurantRoutesTest`: `aGuestReachesThePublicPaths` | Story 1, 2 không token |
| SC-002 | Không đo thời gian; chỉ gián tiếp qua `theNumberOfSqlStatementsDoesNotGrowWithTheNumberOfDishes` và các test cùng họ | **Chỉ smoke**: 14 loại lượt xem, lượt lâu nhất 0,163 giây (lượt 6) |
| SC-003 | `PublicVisibilityMatrixTest` (11 phương thức) | 39 khẳng định trên dữ liệu mẫu (T157) |
| SC-004 | `PublicSearchTest`: `everySpellingOfTheSameKeywordGivesTheSameSetInBothLists` | Story 4 |
| SC-005 | `PublicPriceFilterTest`: `everyCombinationOfCuisinePriceAndKeywordEqualsTheIndependentlyComputedSet` | Story 5 |
| SC-006 | `CacheInvalidationTest` (W01–W17), `CacheConcurrencyTest` | Khối Ghi |
| SC-007 | Không áp dụng (là tiêu chí về việc phủ) | `ket-qua-smoke.md` |
| SC-008 | `RedisDownTest` (đọc và ghi) | Lượt 5 và Docker; ghi gọi thẳng service chỉ kiểm ở máy host |

## 2. Các loại test

| Loại | Lớp tiêu biểu | Chứng minh điều gì | Vì sao chọn | Nếu thiếu thì lỗi nào lọt |
|------|---------------|--------------------|-------------|---------------------------|
| Đơn vị (không Spring, không DB) | `SearchKeywordTest`, `PublicSearchParamsTest`, `CacheEnvelopeTest`, `PublicCachePropertiesTest` | Chuẩn hóa từ khóa, đếm 2–150 ký tự, gom lỗi theo đúng thứ tự, nhận ra bản đệm hỏng | Chạy nhanh, thử được nhiều ca biên (U+0000, NFC, 18 chữ số) | Lỗi biên ở độ dài, thứ tự lỗi, bản đệm sai dạng bị đọc thành phản hồi rỗng |
| Tích hợp với PostgreSQL 16 thật (Testcontainers `postgres:16`) | `PublicRestaurantListTest`, `PublicSearchTest`, `PublicPriceFilterTest`, `PublicVisibilityMatrixTest` | SQL thật cho đúng tập, đúng thứ tự, đúng số câu lệnh | Tìm kiếm dựa vào `unaccent`, `fn_search_text`, trigger và chỉ mục trigram của PostgreSQL. H2 không có các thứ này, hoặc xử lý khác. Ví dụ `unaccent` đổi `％` thành `%`, lỗi này chỉ lộ ra trên PostgreSQL thật | Bỏ dấu sai, ký tự `LIKE` khớp tất cả, câu đếm lệch câu lấy trang |
| Tích hợp với Redis 8 thật (Testcontainers `redis:8`) | `PublicCacheTest`, `CacheInvalidationTest`, `CacheConcurrencyTest`, `cuisine/CuisineTypeCacheTest` | Khóa, thời gian sống, script Lua, số thế hệ | Script Lua và thao tác nguyên tử chỉ đúng khi chạy trong Redis thật. Giả lập (mock) chỉ kiểm được "đã gọi hàm", không kiểm được "Redis đã làm đúng" | Nạp bản cũ khi ghi đồng thời; xóa đệm mà không tăng số thế hệ |
| Lỗi hạ tầng | `RedisDownTest` (container Redis riêng, cổng cố định) | Khi Redis treo (`pause`) hoặc dừng (`stop`): đọc vẫn đúng, chờ tối đa một lần, không nạp lại, ghi vẫn thành công, một dòng `WARN` | Phải dừng Redis thật mới thấy hành vi của Lettuce (`REJECT_COMMANDS`, thời hạn 500 ms) | Service lỗi `500` hoặc treo lâu khi Redis hỏng |
| Đồng thời | `CacheConcurrencyTest` | Lượt đọc chậm chạy cùng lúc với một thao tác ghi thật không nạp bản cũ. Mockito `doAnswer` giữ lượt đọc lại sau khi đã đọc DB, cho ghi chạy xong rồi mới thả | Lỗi đua không lặp lại được nếu chỉ chạy ngẫu nhiên; chặn có chủ đích thì lặp lại được | Khách thấy giá cũ tới 10 phút |
| Gateway (service giả phía sau) | gateway `PublicRestaurantRoutesTest`, `PublicRestaurantRateLimitTest` | Bốn đường công khai, `{id}` chỉ nhận chữ số, header danh tính giả bị xóa, giới hạn tần suất theo địa chỉ | Kiểm cấu hình Gateway mà không cần restaurant-service thật | Mở nhầm `/restaurants/me`; mã không phải số thành công khai |
| Đầu-cuối (smoke) | `scripts/smoke-006.ps1` | Hệ thống thật qua Gateway thật, trên dữ liệu mẫu, ở máy host và Docker; đo SC-002 | Bắt được lỗi cấu hình và lỗi giữa các thành phần mà test từng phần không thấy (ví dụ `%ZZ`) | Lỗi cấu hình Compose, đăng ký Eureka, mạng Docker |

## 3. Bảng đột biến (lấy từ các dòng "Kết quả" trong `tasks.md`)

Cách làm mỗi lần: sửa tay đúng một chỗ, chạy test và thấy đỏ, sửa ngược bằng tay, kiểm `git hash-object` trước và sau bằng nhau, chạy lại thấy xanh. Cả 44 lần đều đỏ.

| Phase | Tệp | Sửa gì | Test đỏ |
|-------|-----|--------|---------|
| 2 (T027) | gateway `application-test.yml` | `{id:[0-9]+}` thành `{id}` | `PublicRestaurantRoutesTest` (14 trượt) |
| 3 (T038) | `PublicRestaurantQuery` | bỏ `approval_status = 'APPROVED'` ở danh sách và câu đếm | `theListShowsOnlyApprovedRestaurantsOpenOrPaused`, `hiddenRestaurantsAreNotCountedOnAnyPage` |
| 3 (T039) | `PublicSql` | đảo quán mở và quán tạm ngưng (`OPEN_FIRST`) | `openComesFirstThenRatingThenCountThenId`, `walkingThroughThePages…` |
| 4 (T052, 2 lần) | `PublicRestaurantQuery` | thực đơn bỏ `deleted_at IS NULL`; lần sau bỏ điều kiện món `APPROVED` | `theMenuShowsOnlyApprovedNotDeletedDishesOfApprovedRestaurants` |
| 4 (T053) | `PublicCache` | nạp đệm bằng `SET`, không kiểm số thế hệ | `aSlowDetailReadDoesNotCacheTheOldValue`, `aSlowMenuReadDoesNotCacheTheOldValue` |
| 4 (T054) | `PublicCache` | đọc số thế hệ sau khi đọc DB | hai ca như T053 |
| 4 (T055, 2 biến thể) | `PublicCache` | vẫn nạp đệm sau khi `MGET` lỗi; biến thể nạp ngầm trên luồng khác | `RedisDownTest` (số dòng `WARN`); `whileRedisHangsAReadWaitsOnceAndDoesNotRefill` |
| 4 (T056) | `PublicCache` | đệm cả kết quả "không tìm thấy" | `aNotFoundResultIsNotCached` |
| 5 (T098, 15 lần) | `DishWriter` (6), `MerchantMenuCategoryService` (4), `MerchantRestaurantService` (2), `AdminDishService.decide` (1), `AdminReviewService` (2) | bỏ từng lời gọi `invalidateAfterCommit` | chỉ đúng ca `wNN` tương ứng; bỏ ở `decide` thì đỏ đúng `w13`, `w14`, `w15` |
| 5 (T099) | `PublicCacheInvalidator` | chạy script ngay trong giao dịch, không đợi `afterCommit` | `theInvalidationScriptIsSentAfterTheCommit`, `aRollbackLeavesTheCacheAndTheGenerationAlone` |
| 5 (T100) | `CacheScripts` | script chỉ `DEL`, không `INCR` | 24 trượt: cả 17 ca `w01`–`w17` và 7 ca của `CacheConcurrencyTest` |
| 5 (T101) | `PublicCacheInvalidator` | bỏ `try/catch` trong `afterCommit` | `everyWriteSucceedsWhileRedisHangs`, `everyWriteSucceedsWhileRedisIsStopped` |
| 6 (bổ sung, 4 lần) | `PublicRestaurantQuery`, `PublicSearchParams` | chỉ khớp loại hình chính; bỏ `is_active`; câu đếm không lọc loại hình; bỏ kiểm U+0000 | `aPrimaryOrSecondaryTypeMatches…`, `aTypeThatIsNoLongerInUse…`, `totalElementsAndPagesFollowTheFilter`, `aNulCharacterIsAnErrorAtCuisineAndTheDatabaseIsNeverAsked` |
| 7 (T125) | `SearchKeyword` | thoát ký tự `LIKE` trước `fn_search_text` | `fullWidthPercentDoesNotMatchEverything` |
| 7 (T126) | `SearchKeyword` | bỏ chặn khóa rỗng | `aKeywordThatIsEmptyAfterTheDatabaseNormalisedItGivesAnEmptyPage` |
| 7 (bổ sung, 5 lần) | `PublicRestaurantQuery`, `PublicDishQuery`, `PublicSql`, `SearchKeyword` | đảo bậc khớp ở hai đường (R1, R2); `DISH_VISIBLE` bỏ `deleted_at`; bỏ bậc "bắt đầu bằng"; bỏ NFC | `anExactNameComesBefore…`, `anExactDishNameComesBefore…`, `searchingTheExactNameOfAHiddenDishFindsNothing`, `theKeywordIsComposedToNfc` |
| 8 (T135, 3 lần) | `PublicSql.PRICE_RANGE` | `>=`, `<=` thành `>`, `<`; chỉ đổi `>=`; chỉ đổi `<=` | `aPriceEqualToEitherEndOfTheRangeIsInsideIt`, `aPriceEqualToEitherEndIsInsideTheRangeOnTheDishListToo` |
| 8 (bổ sung, 2 lần) | `PublicSql`, `PublicDishQuery` | bỏ `DISH_VISIBLE` khỏi lọc giá của quán; đường món không gắn điều kiện giá | `everyCombination…`, `onlyPublicDishesAreConsidered`, `aHiddenDishInsideThePriceRange…` |

Một chỗ đáng nói khi bảo vệ: khi bỏ NFC, chỉ `SearchKeywordTest` đỏ, còn `PublicSearchTest` vẫn xanh. Lý do là `fn_search_text` của database cho cùng kết quả với dạng NFD và NFC (research mục 0.2). Vì vậy test đơn vị là bảo đảm duy nhất của bước NFC.

## 4. Ba ví dụ chi tiết

**Ví dụ 1: đầu mút khoảng giá** (`PublicPriceFilterTest.aPriceEqualToEitherEndOfTheRangeIsInsideIt`).

1. Test tạo năm quán, mỗi quán một món: đúng 20 000, đúng 50 000, 19 999, 50 001 và 35 000 đồng.
2. Lọc `minPrice=20000&maxPrice=50000`: phải ra đúng ba quán 20 000, 50 000 và 35 000. Quán 19 999 và quán 50 001 nằm ngoài, cách đầu mút chỉ 1 đồng.
3. Lọc `minPrice=20001&maxPrice=49999`: chỉ còn quán 35 000. Bước này chứng minh hai đầu mút thật sự được so.
4. Lọc `minPrice=maxPrice=20000`, rồi `minPrice=maxPrice=50000`: mỗi lần ra đúng một quán.
5. Đột biến T135: đổi `>=` thành `>` ở `PublicSql.PRICE_RANGE`. Khi đó quán đúng 20 000 biến mất nên test đỏ. Đổi `<=` thành `<` cũng đỏ.

Test tương tự cho đường tìm món là `aPriceEqualToEitherEndIsInsideTheRangeOnTheDishListToo`.

**Ví dụ 2: xóa đệm khi ghi, kèm bộ đếm thế hệ** (`CacheInvalidationTest`, hàm `writeAndExpectInvalidation` dùng cho W01–W17).

1. Nạp đệm bằng lượt đọc công khai thật: đọc chi tiết và thực đơn, kiểm Redis có `restaurant:detail::{id}` và `restaurant:menu::{id}`. Ở W16 và W17 quán chưa duyệt nên không đọc được; test đặt sẵn hai khóa bằng tay.
2. Ghi lại số thế hệ `restaurant:gen::{id}` trước khi ghi (vắng thì là 0).
3. Chạy thao tác ghi thật qua HTTP, ví dụ W04 đổi giá: `PUT …/price`.
4. Kiểm ba điều:
   - mã HTTP đúng như khi chưa có đệm;
   - số thế hệ tăng **đúng 1**;
   - trong Redis chỉ còn khóa số thế hệ, hai khóa dữ liệu đã mất.
5. Đọc lại thì thấy dữ liệu mới. Ở W04, thực đơn có giá 70 000.

Vì sao cần số thế hệ: một lượt đọc chậm có thể đọc DB trước khi ghi xong, rồi nạp lại bản cũ sau khi đệm đã bị xóa. Lượt đọc vì vậy lấy số thế hệ trước khi đọc DB, và chỉ nạp nếu số đó chưa đổi (script Lua `POPULATE`). `CacheConcurrencyTest` giữ lượt đọc lại đúng ở khe đó để chứng minh điều này. Bằng chứng mỗi lời gọi đều cần thiết là T098: bỏ từng lời gọi thì đúng ca `wNN` tương ứng đỏ. T100 (bỏ `INCR`) làm đỏ cả 17 ca.

**Ví dụ 3: Redis dừng** (`RedisDownTest`, container Redis riêng, cổng cố định để bật lại cùng cổng).

1. Đọc thành công một lần để service đã nối được Redis, rồi xóa bản đệm vừa nạp.
2. Treo Redis bằng `REDIS.pause()`. Đọc chi tiết và thực đơn: phải `200`, đúng dữ liệu, dưới 1 giây (chỉ một lần chờ 500 ms), đúng một dòng `WARN` không chứa dữ liệu, và `/actuator/health` vẫn `UP`. Gỡ treo rồi kiểm Redis không có khóa `restaurant:*`: lượt đọc lỗi không nạp lại.
3. Dừng hẳn bằng `REDIS.stop()`: đọc phải dưới 500 ms, vì Lettuce `REJECT_COMMANDS` từ chối lệnh ngay. Bật lại thì service tự nối lại và đệm trở lại.
4. Ghi: `everyWriteSucceedsWhileRedisIsStopped` chạy đủ 17 thao tác W01–W17. Mỗi thao tác phải có mã HTTP và hình dạng phản hồi như khi Redis chạy, đúng một `WARN` "thao tác=invalidate", dưới 1,5 giây.
5. Qua Gateway thật:
   - Đọc công khai `200`, mất 0,55–0,65 giây (smoke lượt 5 và Docker).
   - Đường cần đăng nhập trả `503`. Đây là hành vi của tính năng 001, vì giới hạn tần suất cần Redis.
   - Ở Docker, container `restaurant-service` vẫn `healthy` (`ket-qua-smoke-docker.md`).

## 5. Giới hạn: những gì test KHÔNG chứng minh

- **`%ZZ` (mã hóa phần trăm sai):**
  - Qua Gateway nhận `400` thân rỗng, không theo định dạng lỗi chuẩn; chưa xác định lớp nào chặn.
  - Gọi thẳng service nhận `500`, lỗi có sẵn từ 004.
  - Không có test tự động cho ca này. Sinh viên đã chọn hoãn, sửa ở một spec riêng (`docs/tien-do-thiet-ke-csdl.md` mục 16.3 g).
- **Hiệu năng ở dữ liệu lớn chưa kiểm:**
  - SC-002 chỉ đo trên dữ liệu mẫu (11 quán, 100 món công khai), máy phát triển, `localhost`.
  - `LIKE '%x%'` với từ khóa 2 ký tự quét toàn bộ chỉ mục; đo ở 100 000 món tổng hợp chỉ là phép đo một lần lúc nghiên cứu (88–122 ms, research 0.3).
  - Chưa có test tải, chưa đo đồng thời nhiều người dùng.
- **Ngoại lệ D46 chưa kiểm:** service khởi động lúc Redis treo thì các lượt đọc chờ nối tiếp. Không có test, theo quyết định ở plan.
- **Script dọn (FR-027) chỉ kiểm tay**, không có test tự động.
- **Ảnh món mẫu** chỉ kiểm được ở Docker. **Ghi khi Redis dừng qua service thật** chỉ kiểm được ở máy host, vì Docker không mở cổng 8084.
- **Lỗi đua** chỉ được chứng minh ở các khe chặn có chủ đích, không phải mọi cách xen kẽ có thể xảy ra.
- **Test và mã do cùng một trợ lý AI viết**, nên có rủi ro test "khớp theo mã" thay vì theo spec. Ba cách đã bù:
  - 44 đột biến thủ công, mỗi lần kiểm test phải đỏ;
  - các test so với tập tính độc lập, ví dụ `everyCombinationOfCuisinePriceAndKeywordEqualsTheIndependentlyComputedSet`, và smoke T157 so với SQL riêng;
  - smoke chạy độc lập qua Gateway thật, trên dữ liệu mẫu do script khác tạo.

  Dù vậy, chỗ nào cả spec lẫn test cùng hiểu sai thì các cách trên không bắt được.

## 6. Cách tự chạy lại

Cần Docker Desktop đang chạy, vì Testcontainers tự kéo `postgres:16` và `redis:8`. Chạy từ gốc kho mã, trong PowerShell:

```powershell
.\mvnw -pl restaurant-service test -Dtest='PublicPriceFilterTest'                                            # một lớp
.\mvnw -pl restaurant-service test -Dtest='PublicPriceFilterTest#aPriceEqualToEitherEndOfTheRangeIsInsideIt' # một phương thức
.\mvnw -pl restaurant-service test -Dtest='CacheInvalidationTest,CacheConcurrencyTest,RedisDownTest'         # nhiều lớp
.\mvnw -pl api-gateway test -Dtest='PublicRestaurantRoutesTest'
.\mvnw test                                                                                                  # toàn bộ, khoảng 12 phút
```

Báo cáo nằm ở `restaurant-service/target/surefire-reports/` và `api-gateway/target/surefire-reports/`:

- `TEST-<lớp>.xml`: từng phương thức và lỗi;
- `<lớp>.txt`: bản tóm tắt.

Smoke: xem `quickstart.md` mục 4. Smoke tạo dữ liệu `smoke6*`, nên chạy xong phải dọn bằng `.\scripts\clean-test-data.ps1` (xem thử) rồi `-Apply`.

**Tự làm một đột biến** (ví dụ ở ví dụ 1). Đừng dùng `git checkout` hay `git restore`, vì sẽ mất mã chưa commit:

```powershell
git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java   # ghi lại mã băm
# Sửa tay: trong PRICE_RANGE đổi "d.price >= :minPrice" thành "d.price > :minPrice"
.\mvnw -pl restaurant-service test -Dtest='PublicPriceFilterTest'                                    # phải ĐỎ
# Sửa ngược đúng chỗ đó bằng tay
git hash-object restaurant-service/src/main/java/vn/giaodoan/restaurant/publicview/PublicSql.java   # phải bằng mã lúc đầu
.\mvnw -pl restaurant-service test -Dtest='PublicPriceFilterTest'                                    # phải XANH
```

Nếu đột biến mà test vẫn xanh nghĩa là có lỗ hổng: phải bổ sung test, không bỏ qua (quy ước trong `tasks.md`).
