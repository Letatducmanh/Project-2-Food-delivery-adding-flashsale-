package vn.giaodoan.flashsale.session;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Không chồng khung giờ (tasks.md T023; FR-103, SC-001; research.md D201): nửa khoảng nên chạm đầu mút hợp lệ; chồng thì
 * {@code 409 SESSION_OVERLAP} kèm {@code details.overlapping}; phiên {@code ACTIVE}, {@code ENDED} vẫn giữ khung giờ,
 * phiên {@code CANCELLED} thì không; sửa phiên không chồng với chính nó. Đây là test đỏ của ĐỘT BIẾN M7.
 */
class SessionOverlapTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @BeforeEach
    void pinClock() {
        clock.setInstant(NOW);
    }

    private static String at(String time) {
        return "2026-12-20T" + time + ":00Z";
    }

    private long create(String name, String start, String end) throws Exception {
        String response = mvc.perform(asAdmin(json(post("/admin/sessions"), body("name", name, "startAt", at(start),
                        "endAt", at(end)))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private org.springframework.test.web.servlet.ResultActions tryCreate(String start, String end) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/sessions"), body("name", "Phiên thử", "startAt", at(start),
                "endAt", at(end)))));
    }

    @Test
    void touchingAtTheBoundaryIsAllowedOnBothSides() throws Exception {
        create("A", "10:00", "11:00");

        create("B sau", "11:00", "12:00");
        create("C trước", "09:00", "10:00");
    }

    @ParameterizedTest(name = "[{0}, {1}) chồng [10:00, 11:00) → 409 SESSION_OVERLAP")
    @CsvSource({"10:30, 11:30", "09:30, 10:30", "10:15, 10:45", "09:00, 12:00", "10:00, 11:00", "10:59, 11:01"})
    void everyOverlapIsRejectedNamingTheOverlappingSession(String start, String end) throws Exception {
        long a = create("Phiên A", "10:00", "11:00");

        tryCreate(start, end)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_OVERLAP"))
                .andExpect(jsonPath("$.details.overlapping.id").value(a))
                .andExpect(jsonPath("$.details.overlapping.name").value("Phiên A"))
                .andExpect(jsonPath("$.details.overlapping.startAt").value(at("10:00")))
                .andExpect(jsonPath("$.details.overlapping.endAt").value(at("11:00")));
    }

    @Test
    void anActiveOrEndedSessionStillHoldsItsTimeFrame() throws Exception {
        fixtures.insertSession("Đang diễn ra", Instant.parse(at("10:00")), Instant.parse(at("11:00")), "ACTIVE");
        fixtures.insertSession("Đã kết thúc", Instant.parse(at("13:00")), Instant.parse(at("14:00")), "ENDED");

        tryCreate("10:30", "11:30").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SESSION_OVERLAP"));
        tryCreate("13:30", "14:30").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SESSION_OVERLAP"));
    }

    @Test
    void aCancelledSessionReleasesItsTimeFrame() throws Exception {
        fixtures.insertSession("Đã hủy", Instant.parse(at("10:00")), Instant.parse(at("11:00")), "CANCELLED");

        tryCreate("10:00", "11:00").andExpect(status().isCreated());
    }

    @Test
    void editingASessionDoesNotCountItselfAsAnOverlap() throws Exception {
        long a = create("A", "10:00", "11:00");

        // chỉ đổi tên, giữ nguyên khung giờ
        mvc.perform(asAdmin(json(put("/admin/sessions/" + a), body("name", "A đổi tên", "startAt", at("10:00"),
                        "endAt", at("11:00"), "version", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("A đổi tên"));
        // thu hẹp và dịch trong chính khung của nó
        mvc.perform(asAdmin(json(put("/admin/sessions/" + a), body("name", "A", "startAt", at("10:10"),
                        "endAt", at("10:50"), "version", 1))))
                .andExpect(status().isOk());
    }

    @Test
    void editingIntoAnotherSessionsFrameIsRejectedAndTheOriginalIsKept() throws Exception {
        long a = create("A", "10:00", "11:00");
        long b = create("B", "12:00", "13:00");

        mvc.perform(asAdmin(json(put("/admin/sessions/" + b), body("name", "B", "startAt", at("10:30"),
                        "endAt", at("12:30"), "version", 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_OVERLAP"))
                .andExpect(jsonPath("$.details.overlapping.id").value(a));

        org.assertj.core.api.Assertions.assertThat(fixtures.sessionVersion(b)).isZero();
    }

    @Test
    void editingToTouchTheBoundaryOfAnotherSessionIsAllowed() throws Exception {
        create("A", "10:00", "11:00");
        long b = create("B", "12:00", "13:00");

        mvc.perform(asAdmin(json(put("/admin/sessions/" + b), body("name", "B", "startAt", at("11:00"),
                        "endAt", at("13:00"), "version", 0))))
                .andExpect(status().isOk());
    }
}
