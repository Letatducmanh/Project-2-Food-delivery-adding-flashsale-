package vn.giaodoan.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Cổng quản trị riêng (8085 khi chạy thật) trả health UP; cổng API (8084) không phục vụ {@code /actuator/**}. Cùng
 * mẫu với {@code ManagementEndpointTest} của identity-service.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
class ManagementEndpointTest extends RestaurantIntegrationTest {

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private Environment environment;

    private static HttpResponse<String> get(String url) throws IOException, InterruptedException {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void healthIsUpOnManagementPort() throws IOException, InterruptedException {
        HttpResponse<String> response = get("http://localhost:" + managementPort + "/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void apiPortDoesNotServeActuator() throws IOException, InterruptedException {
        for (String path : new String[] { "/actuator/health", "/actuator", "/actuator/env", "/actuator/info" }) {
            HttpResponse<String> response = get("http://localhost:" + port + path);

            assertThat(response.statusCode()).as("cổng API %s", path).isIn(401, 403, 404, 405);
            assertThat(response.body()).as("cổng API %s", path).doesNotContain("\"status\":\"UP\"");
        }
    }

    @Test
    void managementPortExposesOnlyHealth() throws IOException, InterruptedException {
        assertThat(get("http://localhost:" + managementPort + "/actuator/env").statusCode()).isEqualTo(404);
        assertThat(get("http://localhost:" + managementPort + "/actuator/beans").statusCode()).isEqualTo(404);
    }

    @Test
    void configuredPortsAre8084And8085() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        var properties = yaml.getObject();

        assertThat(properties).isNotNull();
        assertThat(properties.getProperty("server.port")).isEqualTo("8084");
        assertThat(properties.getProperty("management.server.port")).isEqualTo("8085");
    }

    @Test
    void eurekaRegistersByIpAddress() {
        assertThat(environment.getProperty("eureka.instance.prefer-ip-address", Boolean.class)).isTrue();
    }
}
