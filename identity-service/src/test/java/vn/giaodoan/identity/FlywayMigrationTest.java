package vn.giaodoan.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/**
 * Ngữ cảnh khởi động được với {@code ddl-auto=validate} trên V1, V2 và dữ liệu khởi tạo đúng
 * (Constitution IV: không sửa V1/V2, không V3). Maven đặt V1, V2 từ {@code database/identity-service} vào
 * {@code db/migration} (research.md D15).
 */
class FlywayMigrationTest extends IdentityIntegrationTest {

    @Test
    void migrationFilesAreOnTheClasspath() {
        assertThat(new ClassPathResource("db/migration/V1__init_schema.sql").exists()).isTrue();
        assertThat(new ClassPathResource("db/migration/V2__seed_roles_admin.sql").exists()).isTrue();
    }

    @Test
    void flywayAppliedExactlyV1AndV2Successfully() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank");

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("version")).isEqualTo("1");
        assertThat(rows.get(1).get("version")).isEqualTo("2");
        assertThat(rows).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void threeRolesAreSeeded() {
        List<Map<String, Object>> roles = jdbc.queryForList("SELECT id::int AS id, code FROM roles ORDER BY id");

        assertThat(roles).hasSize(3);
        assertThat(roles.get(0)).containsEntry("code", "CUSTOMER").containsEntry("id", 1);
        assertThat(roles.get(1)).containsEntry("code", "MERCHANT").containsEntry("id", 2);
        assertThat(roles.get(2)).containsEntry("code", "ADMIN").containsEntry("id", 3);
    }

    @Test
    void exactlyOneActiveAdminWithAdminRoleAndNoPhone() {
        List<Map<String, Object>> admins = jdbc.queryForList(
                "SELECT u.status, u.phone, r.code FROM users u JOIN user_roles ur ON ur.user_id = u.id "
                        + "JOIN roles r ON r.id = ur.role_id WHERE u.email = ?", ADMIN_EMAIL);

        assertThat(admins).hasSize(1);
        assertThat(admins.get(0)).containsEntry("status", "ACTIVE").containsEntry("code", "ADMIN");
        assertThat(admins.get(0).get("phone")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, ADMIN_EMAIL))
                .isEqualTo(1);
    }
}
