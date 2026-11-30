package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * SC-010, FR-019: món bị từ chối sửa và gửi lại được nhiều lần liên tiếp, chỉ qua đường HTTP thật (thêm, từ chối, sửa,
 * duyệt). Mỗi vòng món về đúng {@code PENDING}, lý do cũ biến mất, xuất hiện lại CUỐI hàng chờ với
 * {@code RESUBMISSION}, {@code submittedAt} và {@code version} tăng nghiêm ngặt.
 */
class ResubmitCycleTest extends MenuIntegrationTest {

    @Test
    void threeRejectEditCyclesEndInApproval() {
        long rid = approvedRestaurantOf(OWNER).getId();
        JsonNode created = createDish(owner(), RestaurantRequests.validDish());
        long id = created.get("id").asLong();
        Instant previousSubmission = Instant.parse(created.get("submittedAt").asString());
        int previousVersion = created.get("version").asInt();
        assertThat(rejectDish(id, "Lý do vòng 0", admin()).status()).isEqualTo(200);

        for (int round = 1; round <= 3; round++) {
            JsonNode rejected = get(dishUrl(id), owner()).json();
            assertThat(rejected.get("approvalStatus").asString()).isEqualTo("REJECTED");
            assertThat(rejected.get("reviewNote").asString()).isEqualTo("Lý do vòng " + (round - 1));
            long waiting = dishes().dish(rid).name("Món chờ " + round).create().getId();

            Response response = putMultipart(dishUrl(id), owner(),
                    RestaurantRequests.validDishEdit(rejected.get("version").asLong())
                            .replaceField("name", "Bún bò lần " + round));

            assertThat(response.status()).as("vòng %d: %s", round, response.text()).isEqualTo(200);
            JsonNode view = response.json();
            assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
            assertThat(view.get("reviewNote").isNull()).isTrue();
            assertThat(view.get("reviewedBy").isNull()).isTrue();
            assertThat(view.get("reviewedAt").isNull()).isTrue();
            assertThat(dishRow(id).get("resubmitted")).isEqualTo(true);
            Instant submitted = Instant.parse(view.get("submittedAt").asString());
            assertThat(submitted).as("vòng %d: submittedAt tăng", round).isAfter(previousSubmission);
            assertThat(view.get("version").asInt()).as("vòng %d: version tăng", round).isGreaterThan(previousVersion);
            previousSubmission = submitted;
            previousVersion = view.get("version").asInt();

            JsonNode queue = get(ADMIN_DISHES + "/pending?size=100", admin()).json();
            List<Long> ids = pageIds(queue);
            assertThat(ids).contains(waiting);
            assertThat(ids.get(ids.size() - 1)).as("vòng %d: cuối hàng chờ", round).isEqualTo(id);
            assertThat(queue.get("content").get(ids.size() - 1).get("requestType").asString())
                    .isEqualTo("RESUBMISSION");

            if (round < 3) {
                assertThat(rejectDish(id, "Lý do vòng " + round, admin()).status()).isEqualTo(200);
            }
        }

        Response approved = approveDish(id, admin());
        assertThat(approved.status()).as(approved.text()).isEqualTo(200);
        assertThat(approved.json().get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(approved.json().get("requestType").asString()).isEqualTo("RESUBMISSION");
        assertThat(jdbc.queryForList("SELECT event_type FROM outbox_events WHERE aggregate_id = ? "
                + "ORDER BY created_at, id", String.class, String.valueOf(id)))
                .containsExactly("DishRejected", "DishRejected", "DishRejected", "DishApproved");
        assertImagesMatchRows();
    }
}
