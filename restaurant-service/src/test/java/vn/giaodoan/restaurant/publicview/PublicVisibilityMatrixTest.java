package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Ma trận hiển thị của đường đọc công khai (tính năng 006, SC-003, FR-002, FR-003): quán và món ở mọi trạng thái, chỉ
 * những gì khách được thấy mới xuất hiện và được đếm. Phase sau chỉ thêm ca (thực đơn, loại hình, tìm kiếm, giá) trên
 * cùng bộ dữ liệu.
 */
class PublicVisibilityMatrixTest extends RestaurantIntegrationTest {

    private long openId;
    private long pausedId;
    private long pendingId;
    private long rejectedId;

    @BeforeEach
    void restaurantsInEveryState() {
        pendingId = restaurant(11, ApprovalStatus.PENDING, OperatingStatus.PAUSED);
        openId = restaurant(12, ApprovalStatus.APPROVED, OperatingStatus.OPEN);
        rejectedId = restaurant(13, ApprovalStatus.REJECTED, OperatingStatus.PAUSED);
        pausedId = restaurant(14, ApprovalStatus.APPROVED, OperatingStatus.PAUSED);
    }

    private long restaurant(long ownerId, ApprovalStatus approval, OperatingStatus operating) {
        return fixtures().restaurant(ownerId).approval(approval).operating(operating).create().restaurant().getId();
    }

    private JsonNode page(String query) {
        Response response = get("/restaurants" + query, Identity.anonymous());
        assertThat(response.status()).isEqualTo(200);
        return response.json();
    }

    @Test
    void theListShowsOnlyApprovedRestaurantsOpenOrPaused() {
        JsonNode json = page("");

        List<Long> ids = new ArrayList<>();
        json.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        assertThat(ids).containsExactly(openId, pausedId).doesNotContain(pendingId, rejectedId);
        assertThat(json.get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void hiddenRestaurantsAreNotCountedOnAnyPage() {
        List<Long> ids = new ArrayList<>();
        for (int number = 0; number < 4; number++) {
            JsonNode json = page("?size=1&page=" + number);
            assertThat(json.get("totalElements").asLong()).isEqualTo(2);
            assertThat(json.get("totalPages").asInt()).isEqualTo(2);
            json.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        }

        assertThat(ids).containsExactly(openId, pausedId);
    }
}
