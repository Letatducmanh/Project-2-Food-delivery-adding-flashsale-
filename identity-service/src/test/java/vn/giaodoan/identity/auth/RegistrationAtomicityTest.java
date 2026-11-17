package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.identity.outbox.OutboxEvent;
import vn.giaodoan.identity.outbox.OutboxEventRepository;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** SC-007: lỗi ở bước ghi outbox hủy cả {@code users}, {@code user_roles} và {@code outbox_events}. */
class RegistrationAtomicityTest extends IdentityIntegrationTest {

    @MockitoSpyBean
    private OutboxEventRepository outboxEventRepository;

    @AfterEach
    void removeStubbing() {
        Mockito.reset(outboxEventRepository);
    }

    @Test
    void failureWritingOutboxLeavesNoAccountAndRetryWorks() throws Exception {
        doThrow(new IllegalStateException("giả lập lỗi ghi outbox")).when(outboxEventRepository)
                .save(any(OutboxEvent.class));

        registerCustomer(mockMvc, validRegistration())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM users WHERE email = 'khach@example.com'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_roles", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isZero();

        Mockito.reset(outboxEventRepository);

        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(1);
    }
}
