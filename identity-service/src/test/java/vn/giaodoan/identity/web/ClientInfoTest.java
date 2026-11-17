package vn.giaodoan.identity.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** Dấu vết thiết bị (research.md D8): User-Agent cắt 255; địa chỉ lấy phần tử CUỐI của X-Forwarded-For. */
class ClientInfoTest {

    @Test
    void userAgentIsTruncatedTo255() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("User-Agent", "x".repeat(300));

        assertThat(ClientInfo.from(request).userAgent()).hasSize(255);
    }

    @Test
    void missingUserAgentIsNull() {
        assertThat(ClientInfo.from(new MockHttpServletRequest()).userAgent()).isNull();
    }

    @Test
    void ipAddressIsTheLastElementOfForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "1.2.3.4, 10.0.0.9");

        assertThat(ClientInfo.from(request).ipAddress()).isEqualTo("10.0.0.9");
    }

    @Test
    void ipAddressWithSingleElementAndSpacesIsTrimmed() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "  203.0.113.7  ");

        assertThat(ClientInfo.from(request).ipAddress()).isEqualTo("203.0.113.7");
    }

    @Test
    void missingForwardedForFallsBackToRemoteAddress() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.5");

        assertThat(ClientInfo.from(request).ipAddress()).isEqualTo("192.168.1.5");
    }

    @Test
    void ipAddressIsTruncatedTo45() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "9".repeat(60));

        assertThat(ClientInfo.from(request).ipAddress()).hasSize(45);
    }
}
