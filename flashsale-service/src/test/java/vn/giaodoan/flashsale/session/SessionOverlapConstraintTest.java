package vn.giaodoan.flashsale.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Chốt cuối của ràng buộc chồng khung giờ, XÁC ĐỊNH (tasks.md T034, ĐỘT BIẾN M8; FR-103; research.md D201). Truy vấn kiểm
 * trước ({@code findOverlapping}, {@code findOverlappingExcluding}) bị ép trả danh sách rỗng bằng {@code @MockitoSpyBean}
 * (spy bean của Spring Framework 7 / Spring Boot 4), nên việc từ chối KHÔNG thể đến từ bước kiểm trước: chỉ còn ràng buộc
 * {@code ex_flash_sale_sessions_overlap} của database (SQLSTATE {@code 23P01}) và đoạn mã bắt nó ở {@code SessionService}.
 * Không cần đua luồng, nên khác {@code SessionOverlapConcurrentTest} (đường deadlock {@code 40P01} được thử lại, không bảo đảm
 * đỏ khi đột biến). Truy vấn lại phiên chồng cũng bị spy nên {@code details} có thể trống.
 */
class SessionOverlapConstraintTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @MockitoSpyBean
    private FlashSaleSessionRepository sessions;

    private long a;

    @BeforeEach
    void seedAndBypassThePreCheck() {
        clock.setInstant(NOW);
        a = fixtures.insertSession("Phiên A", Instant.parse("2026-12-20T10:00:00Z"),
                Instant.parse("2026-12-20T11:00:00Z"), "SCHEDULED");
        doReturn(List.of()).when(sessions).findOverlapping(any(), any(), any());
        doReturn(List.of()).when(sessions).findOverlappingExcluding(any(), any(), anyLong(), any());
    }

    private int sessionCount() {
        return jdbc.queryForObject("SELECT count(*) FROM flash_sale_sessions", Integer.class);
    }

    @Test
    void creatingAnOverlappingSessionIsRejectedByTheDatabaseConstraintAlone() throws Exception {
        mvc.perform(asAdmin(json(post("/admin/sessions"), body("name", "Phiên B", "startAt", "2026-12-20T10:30:00Z",
                        "endAt", "2026-12-20T11:30:00Z"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_OVERLAP"));

        // kiểm trước đã chạy (và bị ép rỗng); gọi thêm một lần ở bước truy vấn lại sau lỗi 23P01
        verify(sessions, atLeastOnce()).findOverlapping(any(), any(), any());
        assertThat(sessionCount()).as("không ghi thêm hàng nào sau lỗi").isEqualTo(1);
    }

    @Test
    void editingIntoAnOverlappingFrameIsRejectedByTheDatabaseConstraintAlone() throws Exception {
        long b = fixtures.insertSession("Phiên B", Instant.parse("2026-12-20T12:00:00Z"),
                Instant.parse("2026-12-20T13:00:00Z"), "SCHEDULED");

        mvc.perform(asAdmin(json(put("/admin/sessions/" + b), body("name", "Phiên B", "startAt",
                        "2026-12-20T10:30:00Z", "endAt", "2026-12-20T11:30:00Z", "version", 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_OVERLAP"));

        verify(sessions, atLeastOnce()).findOverlappingExcluding(any(), any(), anyLong(), any());
        assertThat(sessionCount()).as("số phiên không đổi").isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT start_at = ? FROM flash_sale_sessions WHERE id = ?", Boolean.class,
                java.sql.Timestamp.from(Instant.parse("2026-12-20T12:00:00Z")), b))
                .as("phiên B giữ nguyên khung giờ cũ").isTrue();
        assertThat(fixtures.sessionVersion(b)).as("phiên B giữ nguyên version").isZero();
        assertThat(fixtures.sessionVersion(a)).isZero();
    }

    @Test
    void aNonOverlappingCreateStillWorksWhileThePreCheckIsBypassed() throws Exception {
        mvc.perform(asAdmin(json(post("/admin/sessions"), body("name", "Phiên C", "startAt", "2026-12-20T11:00:00Z",
                        "endAt", "2026-12-20T12:00:00Z"))))
                .andExpect(status().isCreated());

        assertThat(sessionCount()).isEqualTo(2);
    }
}
