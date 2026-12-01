package vn.giaodoan.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.restaurant.cuisine.CuisineType;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.outbox.OutboxEvent;
import vn.giaodoan.restaurant.outbox.OutboxStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantCuisine;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Ngữ cảnh khởi động được với {@code ddl-auto=validate} trên V1, V2 thật (PostgreSQL 16 thật) và dữ liệu khởi tạo
 * đúng; các ràng buộc mà tính năng 004 dựa vào hoạt động (Constitution IV: V1, V2 không đổi; V3 là của tính năng 005,
 * specs/005-thuc-don/data-model.md mục 3). Maven đặt V1, V2, V3 từ {@code database/restaurant-service} vào
 * {@code db/migration} (research.md D14). Phần cuối kiểm các thực thể
 * ánh xạ đúng khi chạy thật (đọc, ghi, khóa dòng, đổi loại hình), việc mà {@code validate} một mình không bảo đảm.
 */
class FlywayMigrationTest extends RestaurantIntegrationTest {

    private static final int MAX_FILE_BYTES = 10_485_760;

    @Autowired
    private PlatformTransactionManager transactionManager;

    // ---------------------------------------------------------------- Flyway và dữ liệu khởi tạo

    @Test
    void migrationFilesAreOnTheClasspath() {
        assertThat(new ClassPathResource("db/migration/V1__init_schema.sql").exists()).isTrue();
        assertThat(new ClassPathResource("db/migration/V2__seed_cuisine_types.sql").exists()).isTrue();
        // V3 của tính năng 005 (thực đơn): chỉ mục tên danh mục không phân biệt hoa thường, submitted_at, resubmitted
        assertThat(new ClassPathResource("db/migration/V3__menu_categories_ci_and_dish_submission.sql").exists())
                .isTrue();
    }

    @Test
    void flywayAppliedV1V2AndV3Successfully() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank");

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("version")).isEqualTo("1");
        assertThat(rows.get(1).get("version")).isEqualTo("2");
        assertThat(rows.get(2).get("version")).isEqualTo("3");
        assertThat(rows).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void v3AddsSubmittedAtAndResubmittedToDishes() {
        Map<String, Object> submittedAt = column("dishes", "submitted_at");
        assertThat(submittedAt.get("data_type")).isEqualTo("timestamp with time zone");
        assertThat(submittedAt.get("is_nullable")).isEqualTo("NO");

        Map<String, Object> resubmitted = column("dishes", "resubmitted");
        assertThat(resubmitted.get("data_type")).isEqualTo("boolean");
        assertThat(resubmitted.get("is_nullable")).isEqualTo("NO");
        assertThat(String.valueOf(resubmitted.get("column_default"))).isEqualTo("false");
    }

    @Test
    void v3AddsTheCaseInsensitiveCategoryNameIndexAndTheSubmissionQueueIndexAndDropsTheOldPendingIndex() {
        String categoryIndex = indexDefinition("uq_menu_categories_name_ci");
        assertThat(categoryIndex).contains("UNIQUE").contains("lower((name)::text)").contains("restaurant_id");

        String queueIndex = indexDefinition("idx_dishes_pending_queue");
        assertThat(queueIndex).contains("submitted_at").contains("id").contains("PENDING").contains("deleted_at IS NULL");

        assertThat(jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'public' "
                + "AND indexname = 'idx_dishes_pending'")).isEmpty();
        // Ràng buộc của V1 vẫn còn: V3 không làm hỏng uq_menu_categories_name
        assertThat(indexDefinition("uq_menu_categories_name")).contains("UNIQUE");
    }

    private Map<String, Object> column(String table, String column) {
        return jdbc.queryForMap("SELECT data_type, is_nullable, column_default FROM information_schema.columns "
                + "WHERE table_schema = 'public' AND table_name = ? AND column_name = ?", table, column);
    }

    private String indexDefinition(String indexName) {
        List<String> definitions = jdbc.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' AND indexname = ?", String.class,
                indexName);
        assertThat(definitions).as("chỉ mục " + indexName).hasSize(1);
        return definitions.get(0);
    }

    @Test
    void twelveActiveCuisineTypesWithDisplayOrderOneToTwelve() {
        List<Integer> orders = jdbc.queryForList(
                "SELECT display_order::int FROM cuisine_types WHERE is_active ORDER BY display_order", Integer.class);

        assertThat(orders).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
    }

    // ---------------------------------------------------------------- Ràng buộc của restaurants

    @Test
    void onlyApprovedRestaurantsCanBeOpen() {
        assertThatThrownBy(() -> insertRestaurant(1, "PENDING", "OPEN", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_restaurants_open_only_approved");
        assertThatThrownBy(() -> insertRestaurant(2, "REJECTED", "OPEN", "Lý do"))
                .hasMessageContaining("ck_restaurants_open_only_approved");

        insertRestaurant(3, "APPROVED", "OPEN", null);
        assertThat(count("restaurants")).isEqualTo(1);
    }

    @Test
    void rejectedRestaurantNeedsReviewNote() {
        assertThatThrownBy(() -> insertRestaurant(1, "REJECTED", "PAUSED", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_restaurants_reject");

        insertRestaurant(2, "REJECTED", "PAUSED", "Địa chỉ không khớp giấy phép");
        assertThat(count("restaurants")).isEqualTo(1);
    }

    @Test
    void oneRestaurantPerOwner() {
        insertRestaurant(7, "PENDING", "PAUSED", null);

        assertThatThrownBy(() -> insertRestaurant(7, "PENDING", "PAUSED", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_restaurants_owner");
    }

    // ---------------------------------------------------------------- Ràng buộc của restaurant_documents

    @Test
    void documentSizeMustBeBetweenOneAndTenMiB() {
        long restaurantId = insertRestaurant(1, "PENDING", "PAUSED", null);

        assertThatThrownBy(() -> insertDocument(restaurantId, "BUSINESS_LICENSE", "application/pdf", 0, "PENDING", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_restaurant_documents_size");
        assertThatThrownBy(() -> insertDocument(restaurantId, "BUSINESS_LICENSE", "application/pdf",
                MAX_FILE_BYTES + 1, "PENDING", null))
                .hasMessageContaining("ck_restaurant_documents_size");

        insertDocument(restaurantId, "BUSINESS_LICENSE", "application/pdf", 1, "SUPERSEDED", null);
        insertDocument(restaurantId, "FOOD_SAFETY_CERTIFICATE", "image/png", MAX_FILE_BYTES, "PENDING", null);
        assertThat(count("restaurant_documents")).isEqualTo(2);
    }

    @Test
    void onlyPdfJpegAndPngContentTypesAreAccepted() {
        long restaurantId = insertRestaurant(1, "PENDING", "PAUSED", null);

        assertThatThrownBy(() -> insertDocument(restaurantId, "BUSINESS_LICENSE", "text/plain", 10, "PENDING", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_restaurant_documents_mime");
        assertThatThrownBy(() -> insertDocument(restaurantId, "BUSINESS_LICENSE", "application/x-msdownload", 10,
                "PENDING", null))
                .hasMessageContaining("ck_restaurant_documents_mime");

        insertDocument(restaurantId, "BUSINESS_LICENSE", "application/pdf", 10, "SUPERSEDED", null);
        insertDocument(restaurantId, "BUSINESS_LICENSE", "image/jpeg", 10, "SUPERSEDED", null);
        insertDocument(restaurantId, "BUSINESS_LICENSE", "image/png", 10, "PENDING", null);
        assertThat(count("restaurant_documents")).isEqualTo(3);
    }

    @Test
    void rejectedDocumentNeedsReviewNote() {
        long restaurantId = insertRestaurant(1, "PENDING", "PAUSED", null);

        assertThatThrownBy(() -> insertDocument(restaurantId, "BUSINESS_LICENSE", "application/pdf", 10, "REJECTED", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_restaurant_documents_reject");

        insertDocument(restaurantId, "BUSINESS_LICENSE", "application/pdf", 10, "REJECTED", "Ảnh mờ");
        assertThat(count("restaurant_documents")).isEqualTo(1);
    }

    // ---------------------------------------------------------------- Ràng buộc của restaurant_cuisines

    @Test
    void cuisinePositionIsUniquePerRestaurantAndLimitedToOneOrTwo() {
        long restaurantId = insertRestaurant(1, "PENDING", "PAUSED", null);
        jdbc.update("INSERT INTO restaurant_cuisines (restaurant_id, cuisine_type_id, position) VALUES (?, 1, 1)",
                restaurantId);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO restaurant_cuisines (restaurant_id, cuisine_type_id, position) VALUES (?, 2, 1)", restaurantId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_restaurant_cuisines_position");
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO restaurant_cuisines (restaurant_id, cuisine_type_id, position) VALUES (?, 2, 3)", restaurantId))
                .hasMessageContaining("ck_restaurant_cuisines_position");

        jdbc.update("INSERT INTO restaurant_cuisines (restaurant_id, cuisine_type_id, position) VALUES (?, 2, 2)",
                restaurantId);
        assertThat(count("restaurant_cuisines")).isEqualTo(2);
    }

    // ---------------------------------------------------------------- Thực thể ánh xạ đúng khi chạy thật

    @Test
    void restaurantEntityRoundTripsWithVersionTriggerAndUpdatedAt() {
        Instant created = Instant.parse("2026-11-21T09:00:00Z");
        Restaurant saved = restaurantRepository.saveAndFlush(Restaurant.newPending(42L, "Quán Bún Bò Cô Ba",
                "0901234567", "12 Nguyễn Trãi", "Phường Bến Thành", "TP. Hồ Chí Minh", 15_000L, created));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getVersion()).isZero();
        assertThat(jdbc.queryForObject("SELECT search_text FROM restaurants WHERE id = ?", String.class, saved.getId()))
                .as("trigger trg_restaurants_search_text tự điền search_text").isEqualTo("quan bun bo co ba");

        Restaurant loaded = restaurantRepository.findByOwnerId(42L).orElseThrow();
        assertThat(loaded.getApprovalStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(loaded.getOperatingStatus()).isEqualTo(OperatingStatus.PAUSED);
        assertThat(loaded.getDeliveryFee()).isEqualTo(15_000L);
        assertThat(loaded.getCreatedAt()).isEqualTo(created);
        assertThat(loaded.getReviewedBy()).isNull();

        loaded.setName("Quán Phở Cô Ba");
        Restaurant updated = restaurantRepository.saveAndFlush(loaded);

        assertThat(updated.getVersion()).isEqualTo(1);
        assertThat(updated.getUpdatedAt()).isAfter(created);
        assertThat(jdbc.queryForObject("SELECT search_text FROM restaurants WHERE id = ?", String.class, saved.getId()))
                .isEqualTo("quan pho co ba");
    }

    @Test
    void documentAndOutboxEntitiesRoundTrip() {
        Restaurant restaurant = restaurantRepository.saveAndFlush(Restaurant.newPending(42L, "Quán A", "0901234567",
                "1 Lê Lợi", "Phường 1", "TP. Hồ Chí Minh", 0L, Instant.now()));
        Instant now = Instant.parse("2026-11-22T03:15:42Z");

        RestaurantDocument document = restaurantDocumentRepository.saveAndFlush(RestaurantDocument.pending(
                restaurant.getId(), DocumentType.BUSINESS_LICENSE, "gpkd.pdf", UUID.randomUUID() + ".pdf",
                "application/pdf", 183_204, now));
        RestaurantDocument loaded = restaurantDocumentRepository
                .findByIdAndRestaurantId(document.getId(), restaurant.getId()).orElseThrow();

        assertThat(loaded.getStatus()).isEqualTo(DocumentStatus.PENDING);
        assertThat(loaded.getDocType()).isEqualTo(DocumentType.BUSINESS_LICENSE);
        assertThat(loaded.getFileSizeBytes()).isEqualTo(183_204);
        assertThat(loaded.getUploadedAt()).isEqualTo(now);
        assertThat(restaurantDocumentRepository.findByIdAndRestaurantId(document.getId(), restaurant.getId() + 1))
                .isEmpty();
        assertThat(restaurantDocumentRepository.findByRestaurantIdAndStatusNotOrderByDocTypeAscUploadedAtDesc(
                restaurant.getId(), DocumentStatus.SUPERSEDED)).hasSize(1);

        UUID eventId = UUID.randomUUID();
        outboxEventRepository.saveAndFlush(OutboxEvent.pending(eventId, restaurant.getId().toString(),
                "RestaurantApproved", "{\"restaurantId\":" + restaurant.getId() + "}", now));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT aggregate_type, aggregate_id, event_type, topic, status, retry_count::int AS retry_count, "
                        + "payload->>'restaurantId' AS restaurant_id, sent_at FROM outbox_events WHERE id = ?", eventId);
        assertThat(row).containsEntry("aggregate_type", "Restaurant")
                .containsEntry("aggregate_id", restaurant.getId().toString())
                .containsEntry("event_type", "RestaurantApproved")
                .containsEntry("topic", "restaurant-events")
                .containsEntry("status", OutboxStatus.PENDING.name())
                .containsEntry("retry_count", 0)
                .containsEntry("restaurant_id", restaurant.getId().toString());
        assertThat(row.get("sent_at")).isNull();
        assertThat(outboxEventRepository.findById(eventId)).isPresent();
    }

    @Test
    void cuisineTypesAreReadAsShortIdsAndFilteredByActive() {
        List<CuisineType> active = cuisineTypeRepository.findByActiveTrueOrderByDisplayOrderAsc();

        assertThat(active).hasSize(12);
        assertThat(active.get(0).getName()).isEqualTo("Cơm");
        assertThat(active.get(0).getSlug()).isEqualTo("com");
        assertThat(active.get(0).getDisplayOrder()).isEqualTo((short) 1);
        assertThat(active.get(11).getName()).isEqualTo("Hải sản");
        assertThat(cuisineTypeRepository.findAllByIdInAndActiveTrue(List.of((short) 1, (short) 2, (short) 999)))
                .extracting(CuisineType::getId).containsExactlyInAnyOrder((short) 1, (short) 2);
    }

    @Test
    void rowLockQueriesRunInsideATransaction() {
        Restaurant restaurant = restaurantRepository.saveAndFlush(Restaurant.newPending(42L, "Quán A", "0901234567",
                "1 Lê Lợi", "Phường 1", "TP. Hồ Chí Minh", 0L, Instant.now()));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        Long lockedById = tx.execute(status -> restaurantRepository.findByIdForUpdate(restaurant.getId())
                .orElseThrow().getId());
        Long lockedByOwner = tx.execute(status -> restaurantRepository.findByOwnerIdForUpdate(42L)
                .orElseThrow().getId());

        assertThat(lockedById).isEqualTo(restaurant.getId());
        assertThat(lockedByOwner).isEqualTo(restaurant.getId());
        Boolean missingIsEmpty = tx.execute(status -> restaurantRepository
                .findByIdForUpdate(restaurant.getId() + 1).isEmpty());
        assertThat(missingIsEmpty).isTrue();
    }

    @Test
    void swappingCuisinePositionsWorksByBulkDeleteThenInsert() {
        Restaurant restaurant = restaurantRepository.saveAndFlush(Restaurant.newPending(42L, "Quán A", "0901234567",
                "1 Lê Lợi", "Phường 1", "TP. Hồ Chí Minh", 0L, Instant.now()));
        Long id = restaurant.getId();
        restaurantCuisineRepository.saveAllAndFlush(List.of(new RestaurantCuisine(id, (short) 2, (short) 1),
                new RestaurantCuisine(id, (short) 1, (short) 2)));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        tx.executeWithoutResult(status -> {
            restaurantCuisineRepository.deleteByRestaurantId(id);
            // cùng khóa (id, 1) và (id, 2) nhưng đổi vị trí: sẽ vi phạm uq_restaurant_cuisines_position nếu thay tập hợp
            restaurantCuisineRepository.saveAllAndFlush(List.of(new RestaurantCuisine(id, (short) 1, (short) 1),
                    new RestaurantCuisine(id, (short) 2, (short) 2)));
        });

        assertThat(restaurantCuisineRepository.findByRestaurantIdOrderByPositionAsc(id))
                .extracting(RestaurantCuisine::getCuisineTypeId, RestaurantCuisine::getPosition)
                .containsExactly(org.assertj.core.groups.Tuple.tuple((short) 1, (short) 1),
                        org.assertj.core.groups.Tuple.tuple((short) 2, (short) 2));
    }

    // ---------------------------------------------------------------- hàm trợ giúp

    private long insertRestaurant(long ownerId, String approval, String operating, String reviewNote) {
        return jdbc.queryForObject(
                "INSERT INTO restaurants (owner_id, name, phone, street, ward, province, approval_status, "
                        + "operating_status, review_note) VALUES (?, 'Quán thử', '0901234567', '12 Nguyễn Trãi', "
                        + "'Phường 1', 'TP. Hồ Chí Minh', ?, ?, ?) RETURNING id",
                Long.class, ownerId, approval, operating, reviewNote);
    }

    private void insertDocument(long restaurantId, String docType, String contentType, int size, String status,
            String reviewNote) {
        jdbc.update("INSERT INTO restaurant_documents (restaurant_id, doc_type, file_name, file_url, content_type, "
                + "file_size_bytes, status, review_note) VALUES (?, ?, 'gpkd.pdf', ?, ?, ?, ?, ?)",
                restaurantId, docType, UUID.randomUUID() + ".pdf", contentType, size, status, reviewNote);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
