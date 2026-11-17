package vn.giaodoan.identity;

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
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Cổng quản trị riêng (8083 khi chạy thật) trả health UP; Eureka đăng ký bằng IP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
class ManagementEndpointTest extends IdentityIntegrationTest {

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private Environment environment;

    @Test
    void healthIsUpOnManagementPort() throws IOException, InterruptedException {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + "/actuator/health")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void configuredPortsAre8082And8083() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        var properties = yaml.getObject();

        assertThat(properties).isNotNull();
        assertThat(properties.getProperty("server.port")).isEqualTo("8082");
        assertThat(properties.getProperty("management.server.port")).isEqualTo("8083");
    }

    @Test
    void eurekaRegistersByIpAddress() {
        assertThat(environment.getProperty("eureka.instance.prefer-ip-address", Boolean.class)).isTrue();
    }
}
