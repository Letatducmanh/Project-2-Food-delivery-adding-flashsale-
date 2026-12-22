package vn.giaodoan.flashsale.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * API quản lý phiên của Admin (tasks.md T025; FR-101, FR-102, FR-104, FR-105, FR-106; contracts/admin-api.md mục 1–4):
 * tạo, liệt kê theo trạng thái (thứ tự, phân trang), sửa và hủy kèm {@code version}, lỗi 400/403/404/409.
 */
class AdminSessionApiTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final String START = "2026-12-20T05:00:00Z";
    private static final String END = "2026-12-20T06:00:00Z";

    @BeforeEach
    void pinClock() {
        clock.setInstant(NOW);
    }

    private ResultActions create(Object name, Object startAt, Object endAt) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/sessions"),
                body("name", name, "startAt", startAt, "endAt", endAt))));
    }

    private long createdId() throws Exception {
        String response = create("Flash Sale trưa 12h", START, END).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private ResultActions update(long id, Object name, Object startAt, Object endAt, Object version) throws Exception {
        return mvc.perform(asAdmin(json(put("/admin/sessions/" + id),
                body("name", name, "startAt", startAt, "endAt", endAt, "version", version))));
    }

    private ResultActions cancel(long id, Object reason, Object version) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/sessions/" + id + "/cancel"),
                body("reason", reason, "version", version))));
    }

    // ----- tạo -----

    @Test
    void createReturns201WithTheSessionAndRecordsTheAdmin() throws Exception {
        create("Flash Sale trưa 12h", START, END)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Flash Sale trưa 12h"))
                .andExpect(jsonPath("$.startAt").value(START))
                .andExpect(jsonPath("$.endAt").value(END))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.cancelReason").doesNotExist())
                .andExpect(jsonPath("$.createdBy").doesNotExist())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());

        assertThat(jdbc.queryForObject("SELECT created_by FROM flash_sale_sessions", Long.class)).isEqualTo(1L);
    }

    @Test
    void createWithBadFieldsReportsEachFieldAndStoresNothing() throws Exception {
        create(" ", "2026-12-17T00:00:00Z", "2026-12-16T00:00:00Z")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[1].field").value("startAt"))
                .andExpect(jsonPath("$.errors[2].field").value("endAt"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_sessions", Integer.class)).isZero();
    }

    @Test
    void aTimeWithoutAZoneIsAFieldErrorNotAGenericJsonError() throws Exception {
        create("Phiên", "2026-12-20T12:00:00", END)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("startAt"));
    }

    // ----- liệt kê -----

    @Test
    void listFiltersByStatusAndSortsAscendingForScheduledAndActiveDescendingForTheOthers() throws Exception {
        fixtures.insertSession("S1", Instant.parse("2026-12-21T05:00:00Z"), Instant.parse("2026-12-21T06:00:00Z"), "SCHEDULED");
        fixtures.insertSession("S2", Instant.parse("2026-12-20T05:00:00Z"), Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");
        fixtures.insertSession("A1", Instant.parse("2026-12-19T05:00:00Z"), Instant.parse("2026-12-19T06:00:00Z"), "ACTIVE");
        fixtures.insertSession("E1", Instant.parse("2026-12-10T05:00:00Z"), Instant.parse("2026-12-10T06:00:00Z"), "ENDED");
        fixtures.insertSession("E2", Instant.parse("2026-12-11T05:00:00Z"), Instant.parse("2026-12-11T06:00:00Z"), "ENDED");
        fixtures.insertSession("C1", Instant.parse("2026-12-12T05:00:00Z"), Instant.parse("2026-12-12T06:00:00Z"), "CANCELLED");

        assertNames("/admin/sessions?status=SCHEDULED", "S2", "S1");
        assertNames("/admin/sessions?status=ACTIVE", "A1");
        assertNames("/admin/sessions?status=ENDED", "E2", "E1");
        assertNames("/admin/sessions?status=CANCELLED", "C1");
        // không lọc: giảm dần theo giờ bắt đầu
        assertNames("/admin/sessions", "S1", "S2", "A1", "C1", "E2", "E1");
    }

    private void assertNames(String url, String... names) throws Exception {
        String response = mvc.perform(asAdmin(get(url))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> actual = JsonPath.read(response, "$.content[*].name");
        assertThat(actual).as(url).containsExactly(names);
    }

    @Test
    void listIsPaged() throws Exception {
        for (int i = 0; i < 5; i++) {
            fixtures.insertSession("P" + i, Instant.parse("2026-12-2" + i + "T05:00:00Z"),
                    Instant.parse("2026-12-2" + i + "T06:00:00Z"), "SCHEDULED");
        }

        mvc.perform(asAdmin(get("/admin/sessions?status=SCHEDULED&page=1&size=2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("P2"));
        mvc.perform(asAdmin(get("/admin/sessions")))
                .andExpect(jsonPath("$.size").value(20));
    }

    @ParameterizedTest
    @ValueSource(strings = {"status=UNKNOWN", "status=scheduled", "page=-1", "size=0", "size=101", "page=abc"})
    void badListParametersAre400ValidationError(String query) throws Exception {
        mvc.perform(asAdmin(get("/admin/sessions?" + query)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // ----- sửa -----

    @Test
    void editChangesTheSessionAndRaisesTheVersion() throws Exception {
        long id = createdId();

        update(id, "Tên mới", "2026-12-21T05:00:00Z", "2026-12-21T06:30:00Z", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Tên mới"))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T05:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T06:30:00Z"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.status").value("SCHEDULED"));
    }

    @Test
    void editWithoutAVersionIs400AtTheVersionField() throws Exception {
        long id = createdId();

        update(id, "Tên", START, END, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("version"));
    }

    @Test
    void editWithAStaleVersionIs409VersionConflict() throws Exception {
        long id = createdId();
        update(id, "Lần một", START, END, 0).andExpect(status().isOk());

        update(id, "Lần hai với version cũ", START, END, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));

        assertThat(jdbc.queryForObject("SELECT name FROM flash_sale_sessions", String.class)).isEqualTo("Lần một");
    }

    @Test
    void editOrCancelWithAFloatVersionIs400ValidationErrorNotTruncatedToAnInteger() throws Exception {
        long id = createdId();

        // 1.5 không được cắt thành 1 (và 0.9 không thành 0): cấu hình Jackson của T031
        mvc.perform(asAdmin(json(put("/admin/sessions/" + id), "{\"name\":\"Tên\",\"startAt\":\"" + START
                        + "\",\"endAt\":\"" + END + "\",\"version\":1.5}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(asAdmin(json(put("/admin/sessions/" + id), "{\"name\":\"Tên\",\"startAt\":\"" + START
                        + "\",\"endAt\":\"" + END + "\",\"version\":0.9}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(asAdmin(json(post("/admin/sessions/" + id + "/cancel"), "{\"reason\":\"Lý do\",\"version\":1.5}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(fixtures.sessionVersion(id)).isZero();
        assertThat(fixtures.sessionStatus(id)).isEqualTo("SCHEDULED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "ENDED", "CANCELLED"})
    void editOrCancelOfASessionThatIsNotScheduledIs409WithTheCurrentStatus(String status) throws Exception {
        long id = fixtures.insertSession("Phiên", Instant.parse("2026-12-20T05:00:00Z"),
                Instant.parse("2026-12-20T06:00:00Z"), status);

        update(id, "Đổi", START, END, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"))
                .andExpect(jsonPath("$.details.currentStatus").value(status));
        cancel(id, "Lý do", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"))
                .andExpect(jsonPath("$.details.currentStatus").value(status));
    }

    // ----- hủy -----

    @Test
    void cancelSetsTheStatusTheReasonAndKeepsTheItemsAsTheyWere() throws Exception {
        long id = createdId();
        long pending = fixtures.insertItem(id, 901, 144, 77, 10, "PENDING");
        long approved = fixtures.insertItem(id, 902, 144, 77, 10, "APPROVED");

        cancel(id, "  Trùng sự kiện khác  ", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Trùng sự kiện khác"))
                .andExpect(jsonPath("$.version").value(1));

        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, pending))
                .isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, approved))
                .isEqualTo("APPROVED");
    }

    @Test
    void cancelNeedsAReasonOfOneToTwoHundredFiftyFiveCharacters() throws Exception {
        long id = createdId();

        for (Object bad : new Object[] {null, "", "   ", "a".repeat(256)}) {
            cancel(id, bad, 0)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors[0].field").value("reason"));
        }
        assertThat(fixtures.sessionStatus(id)).isEqualTo("SCHEDULED");
    }

    @Test
    void cancelWithAStaleVersionIs409VersionConflict() throws Exception {
        long id = createdId();
        update(id, "Đổi", START, END, 0).andExpect(status().isOk());

        cancel(id, "Lý do", 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    }

    // ----- không tìm thấy, vai trò -----

    @ParameterizedTest
    @ValueSource(strings = {"999999", "abc", "1.5", "99999999999999999999"})
    void anUnknownOrNonNumericSessionIdIs404SessionNotFound(String id) throws Exception {
        mvc.perform(asAdmin(json(put("/admin/sessions/" + id), body("name", "Tên", "startAt", START, "endAt", END,
                        "version", 0))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
        mvc.perform(asAdmin(json(post("/admin/sessions/" + id + "/cancel"), body("reason", "Lý do", "version", 0))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
    }

    @Test
    void onlyAnAdminMayCallTheAdminPaths() throws Exception {
        mvc.perform(asMerchant(7, get("/admin/sessions")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(asMerchant(7, json(post("/admin/sessions"), body("name", "x", "startAt", START, "endAt", END))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/sessions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_sessions", Integer.class)).isZero();
    }

    // ----- phiên đã qua giờ bắt đầu nhưng còn SCHEDULED (Edge Cases) -----

    @Test
    void aScheduledSessionPastItsStartCanBeCancelledButEditedOnlyWithAFutureStart() throws Exception {
        long id = createdId();
        jdbc.update("UPDATE flash_sale_sessions SET start_at = ?, end_at = ? WHERE id = ?",
                java.sql.Timestamp.from(NOW.minusSeconds(600)), java.sql.Timestamp.from(NOW.plusSeconds(3000)), id);

        // sửa với giờ bắt đầu đã qua: lỗi trường startAt
        update(id, "Tên", NOW.minusSeconds(600).toString(), NOW.plusSeconds(3000).toString(), 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("startAt"));
        // sửa với giờ bắt đầu mới ở tương lai: được
        update(id, "Tên", START, END, 0).andExpect(status().isOk());
        // hủy: được kể cả khi giờ bắt đầu đã qua
        jdbc.update("UPDATE flash_sale_sessions SET start_at = ?, end_at = ? WHERE id = ?",
                java.sql.Timestamp.from(NOW.minusSeconds(600)), java.sql.Timestamp.from(NOW.plusSeconds(3000)), id);
        cancel(id, "Hủy khi đã quá giờ", 1).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void theResponseNeverCarriesInternalFields() throws Exception {
        long id = createdId();

        String response = mvc.perform(asAdmin(get("/admin/sessions"))).andReturn().getResponse().getContentAsString();

        assertThat(response).doesNotContain("createdBy", "created_by");
        Map<String, Object> first = JsonPath.read(response, "$.content[0]");
        assertThat(first.keySet()).containsExactlyInAnyOrder("id", "name", "startAt", "endAt", "status", "cancelReason",
                "version", "createdAt", "updatedAt");
        assertThat(((Number) first.get("id")).longValue()).isEqualTo(id);
    }
}
