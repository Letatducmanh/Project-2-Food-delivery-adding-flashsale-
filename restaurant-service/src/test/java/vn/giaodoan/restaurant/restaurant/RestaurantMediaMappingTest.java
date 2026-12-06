package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * Ánh xạ ba cột có sẵn của {@code restaurants} (tính năng 007, research.md D62): {@code description},
 * {@code logo_url}, {@code cover_image_url} thành {@code description}, {@code logoKey}, {@code coverKey}. Không {@code V4}:
 * ngữ cảnh khởi động được với {@code ddl-auto=validate} trên đúng V1 đến V3.
 */
class RestaurantMediaMappingTest extends RestaurantIntegrationTest {

    private static final long OWNER = 501L;
    private static final String LOGO_KEY = "11111111-1111-1111-1111-111111111111.jpg";
    private static final String COVER_KEY = "22222222-2222-2222-2222-222222222222.png";
    private static final String DESCRIPTION = "Quán phở gia truyền.\nMở cửa từ sáng.";

    private long approvedRestaurantWithMedia() {
        return fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).description(DESCRIPTION)
                .logoKey(LOGO_KEY).coverKey(COVER_KEY).create().restaurant().getId();
    }

    private long plainRestaurant() {
        return fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).create().restaurant().getId();
    }

    @Test
    void theThreeColumnsAreWrittenAndReadBackThroughTheEntity() {
        long id = approvedRestaurantWithMedia();

        Restaurant loaded = restaurantRepository.findById(id).orElseThrow();
        assertThat(loaded.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(loaded.getLogoKey()).isEqualTo(LOGO_KEY);
        assertThat(loaded.getCoverKey()).isEqualTo(COVER_KEY);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT description, logo_url, cover_image_url FROM restaurants WHERE id = ?", id);
        assertThat(row).containsEntry("description", DESCRIPTION).containsEntry("logo_url", LOGO_KEY)
                .containsEntry("cover_image_url", COVER_KEY);
    }

    @Test
    void aNewRestaurantHasThreeNullFieldsAndTheInsertSucceeds() {
        Restaurant fresh = Restaurant.newPending(OWNER, "Quán mới", "0901234567", "1 Lê Lợi", "Phường 1", "TP. Hồ Chí Minh",
                0L, Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(fresh.getDescription()).isNull();
        assertThat(fresh.getLogoKey()).isNull();
        assertThat(fresh.getCoverKey()).isNull();

        Restaurant saved = restaurantRepository.saveAndFlush(fresh);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT description, logo_url, cover_image_url FROM restaurants WHERE id = ?", saved.getId());
        assertThat(row.get("description")).isNull();
        assertThat(row.get("logo_url")).isNull();
        assertThat(row.get("cover_image_url")).isNull();
    }

    @Test
    void aFixtureWithoutMediaLeavesTheColumnsNull() {
        long id = plainRestaurant();

        Restaurant loaded = restaurantRepository.findById(id).orElseThrow();
        assertThat(loaded.getDescription()).isNull();
        assertThat(loaded.getLogoKey()).isNull();
        assertThat(loaded.getCoverKey()).isNull();
    }

    @Test
    void fiveHundredEmojiFitTheThousandCharacterColumnAndReadBackWhole() {
        long id = plainRestaurant();
        String description = "😀".repeat(500);

        Restaurant restaurant = restaurantRepository.findById(id).orElseThrow();
        restaurant.setDescription(description);
        restaurant.markUpdated(restaurant.getUpdatedAt().plusSeconds(1));
        restaurantRepository.saveAndFlush(restaurant);

        assertThat(jdbc.queryForObject("SELECT char_length(description) FROM restaurants WHERE id = ?", Integer.class,
                id)).isEqualTo(500);
        assertThat(restaurantRepository.findById(id).orElseThrow().getDescription()).isEqualTo(description);
    }

    @Test
    void changingTheThreeFieldsInOneWriteRaisesTheVersionByExactlyOne() {
        long id = plainRestaurant();
        Restaurant restaurant = restaurantRepository.findById(id).orElseThrow();
        int before = restaurant.getVersion();

        restaurant.setDescription(DESCRIPTION);
        restaurant.setLogoKey(LOGO_KEY);
        restaurant.setCoverKey(COVER_KEY);
        restaurant.markUpdated(restaurant.getUpdatedAt().plusSeconds(1));
        Restaurant saved = restaurantRepository.saveAndFlush(restaurant);

        assertThat(saved.getVersion()).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("SELECT version FROM restaurants WHERE id = ?", Integer.class, id))
                .isEqualTo(before + 1);
    }

    @Test
    void clearingTheThreeFieldsStoresNullNotAnEmptyString() {
        long id = approvedRestaurantWithMedia();
        Restaurant restaurant = restaurantRepository.findById(id).orElseThrow();

        restaurant.setDescription(null);
        restaurant.setLogoKey(null);
        restaurant.setCoverKey(null);
        restaurant.markUpdated(restaurant.getUpdatedAt().plusSeconds(1));
        restaurantRepository.saveAndFlush(restaurant);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT description, logo_url, cover_image_url FROM restaurants WHERE id = ?", id);
        assertThat(row.get("description")).isNull();
        assertThat(row.get("logo_url")).isNull();
        assertThat(row.get("cover_image_url")).isNull();
    }

    @Test
    void changingTheDescriptionDoesNotTouchSearchTextBecauseTheTriggerOnlyFiresOnName() {
        long id = plainRestaurant();
        String searchBefore = jdbc.queryForObject("SELECT search_text FROM restaurants WHERE id = ?", String.class, id);
        assertThat(searchBefore).isNotBlank();

        Restaurant restaurant = restaurantRepository.findById(id).orElseThrow();
        restaurant.setDescription("Phở bò tái nạm gầu");
        restaurant.markUpdated(restaurant.getUpdatedAt().plusSeconds(1));
        restaurantRepository.saveAndFlush(restaurant);

        assertThat(jdbc.queryForObject("SELECT search_text FROM restaurants WHERE id = ?", String.class, id))
                .isEqualTo(searchBefore);
    }

    @Test
    void writingTheThreeFieldsDoesNotChangeAnyOtherTable() {
        long id = approvedRestaurantWithMedia();
        Map<String, List<Map<String, Object>>> before = TableDump.take(jdbc);

        Restaurant restaurant = restaurantRepository.findById(id).orElseThrow();
        restaurant.setDescription("Mô tả khác");
        restaurant.setLogoKey(null);
        restaurant.markUpdated(restaurant.getUpdatedAt().plusSeconds(1));
        restaurantRepository.saveAndFlush(restaurant);
        Map<String, List<Map<String, Object>>> after = TableDump.take(jdbc);

        assertThat(before).isNotEmpty();
        before.forEach((table, rows) -> {
            if (!table.equals("restaurants")) {
                assertThat(after.get(table)).as(table).isEqualTo(rows);
            }
        });
    }
}
