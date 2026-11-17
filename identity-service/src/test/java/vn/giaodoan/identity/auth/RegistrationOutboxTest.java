package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** UserRegistered ghi vào outbox cùng giao dịch với tài khoản; chưa có job phát (FR-010). */
class RegistrationOutboxTest extends IdentityIntegrationTest {

    @Test
    void exactlyOnePendingUserRegisteredEventIsWritten() throws Exception {
        MvcResult result = registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated()).andReturn();
        long userId = JSON.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT id::text AS id, aggregate_type, aggregate_id, event_type, topic, status, retry_count, "
                        + "sent_at, last_error, payload::text AS payload FROM outbox_events");
        assertThat(row.get("aggregate_type")).isEqualTo("User");
        assertThat(row.get("aggregate_id")).isEqualTo(Long.toString(userId));
        assertThat(row.get("event_type")).isEqualTo("UserRegistered");
        assertThat(row.get("topic")).isEqualTo("user-events");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("sent_at")).isNull();
        assertThat(row.get("last_error")).isNull();
    }

    @Test
    void payloadHasExactlyTheFiveKeysAndNoSecrets() throws Exception {
        MvcResult result = registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated()).andReturn();
        long userId = JSON.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        Map<String, Object> row = jdbc.queryForMap("SELECT id::text AS id, payload::text AS payload FROM outbox_events");
        var payload = JSON.readTree((String) row.get("payload"));

        assertThat(payload.isObject()).as("payload là đối tượng JSON, không phải chuỗi JSON").isTrue();
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "userId", "email", "fullName", "role");
        assertThat(payload.get("eventId").asString()).isEqualTo(row.get("id"));
        assertThat(payload.get("userId").asLong()).isEqualTo(userId);
        assertThat(payload.get("email").asString()).isEqualTo("khach@example.com");
        assertThat(payload.get("fullName").asString()).isEqualTo("Nguyễn Văn A");
        assertThat(payload.get("role").asString()).isEqualTo("CUSTOMER");
        assertThat((String) row.get("payload")).doesNotContain("phone", "password", "passwordHash", "0901234567");
    }

    @Test
    void nothingIsPublishedBecauseThereIsNoJob() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        Thread.sleep(2500);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status <> 'PENDING'", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE sent_at IS NOT NULL", Integer.class))
                .isZero();
    }
}
