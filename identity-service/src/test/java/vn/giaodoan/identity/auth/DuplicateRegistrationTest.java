package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/**
 * Test bắt buộc: đăng ký trùng email (FR-005, FR-006). Email so sau chuẩn hóa; số điện thoại so ở dạng 10 chữ số
 * liền; yêu cầu song song cùng email chỉ một thành công và không có {@code 500}.
 */
class DuplicateRegistrationTest extends IdentityIntegrationTest {

    @Test
    void secondRegistrationWithSameEmailInOtherCaseIs409AndWritesNothing() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());
        int users = count("users");
        int roles = count("user_roles");
        int events = count("outbox_events");

        Map<String, Object> body = validRegistration();
        body.put("email", " KHACH@example.com ");
        body.put("phone", "0912345678");
        registerCustomer(mockMvc, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Email đã được dùng"))
                .andExpect(jsonPath("$.errors[?(@.field=='phone')]").doesNotExist());

        assertThat(count("users")).isEqualTo(users);
        assertThat(count("user_roles")).isEqualTo(roles);
        assertThat(count("outbox_events")).isEqualTo(events);
    }

    @Test
    void samePhoneInAnotherFormatIs409OnPhoneField() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        Map<String, Object> body = validRegistration();
        body.put("email", "khac@example.com");
        body.put("phone", "0901.234.567");
        registerCustomer(mockMvc, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.errors[?(@.field=='phone')].message").value("Số điện thoại đã được dùng"))
                .andExpect(jsonPath("$.errors[?(@.field=='email')]").doesNotExist());
    }

    @Test
    void bothDuplicatedReportsBothFields() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        registerCustomer(mockMvc, validRegistration())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Email đã được dùng"))
                .andExpect(jsonPath("$.errors[?(@.field=='phone')].message").value("Số điện thoại đã được dùng"));
    }

    @Test
    void emailOfTheSeededAdminIsTaken() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("email", ADMIN_EMAIL);

        registerCustomer(mockMvc, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Email đã được dùng"));
    }

    @Test
    void parallelRegistrationsWithSameEmailGiveOneCreatedAndTheRestConflict() throws Exception {
        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String phone = String.format("0900000%03d", i);
                futures.add(pool.submit(() -> {
                    Map<String, Object> body = validRegistration();
                    body.put("email", "song.song@example.com");
                    body.put("phone", phone);
                    ready.countDown();
                    go.await();
                    return registerCustomer(mockMvc, body).andReturn().getResponse().getStatus();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }

            assertThat(statuses).as("mã trạng thái của %d yêu cầu song song", threads)
                    .doesNotContain(500)
                    .containsOnly(201, 409);
            assertThat(statuses.stream().filter(code -> code == 201).count()).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM users WHERE email = 'song.song@example.com'", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM outbox_events WHERE payload ->> 'email' = 'song.song@example.com'",
                    Integer.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
