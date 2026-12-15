package vn.giaodoan.payment.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Địa chỉ khách cho {@code vnp_IpAddr} (research.md D149; cùng quy ước {@code ClientInfo} của identity-service): phần tử
 * CUỐI của {@code X-Forwarded-For} (Gateway nối địa chỉ kết nối TCP vào cuối, giá trị khách tự gửi nằm trước), thiếu thì
 * {@code getRemoteAddr()}; {@code ::1} thành {@code 127.0.0.1}; dưới 7 ký tự thì {@code 127.0.0.1}; cắt còn 45.
 */
class ClientIpTest {

    private static MockHttpServletRequest request(String forwardedFor, String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    @Test
    void theLastElementOfXForwardedForWins() {
        assertThat(ClientIp.resolve(request("203.0.113.7", "10.0.0.5"))).isEqualTo("203.0.113.7");
        assertThat(ClientIp.resolve(request("1.2.3.4, 198.51.100.20", "10.0.0.5"))).isEqualTo("198.51.100.20");
    }

    @Test
    void valuesTheCustomerSendsAtTheStartOfTheListAreIgnored() {
        assertThat(ClientIp.resolve(request("6.6.6.6, 7.7.7.7, 198.51.100.20", "10.0.0.5"))).isEqualTo("198.51.100.20");
        assertThat(ClientIp.resolve(request("evil, 198.51.100.21 ", "10.0.0.5"))).isEqualTo("198.51.100.21");
    }

    @Test
    void withoutTheHeaderTheRemoteAddressIsUsed() {
        assertThat(ClientIp.resolve(request(null, "192.0.2.44"))).isEqualTo("192.0.2.44");
    }

    @Test
    void aBlankHeaderFallsBackToTheRemoteAddress() {
        assertThat(ClientIp.resolve(request("   ", "192.0.2.44"))).isEqualTo("192.0.2.44");
    }

    @ParameterizedTest(name = "{0} → 127.0.0.1")
    @ValueSource(strings = {"::1", "0:0:0:0:0:0:0:1"})
    void ipv6LoopbackBecomesIpv4Loopback(String address) {
        assertThat(ClientIp.resolve(request(null, address))).isEqualTo("127.0.0.1");
        assertThat(ClientIp.resolve(request(address, "10.0.0.5"))).isEqualTo("127.0.0.1");
    }

    @ParameterizedTest(name = "\"{0}\" → 127.0.0.1")
    @ValueSource(strings = {"", "1.2.3", "abc", "::"})
    void anAddressShorterThanSevenCharactersBecomesLoopback(String address) {
        assertThat(ClientIp.resolve(request(null, address))).isEqualTo("127.0.0.1");
        assertThat(ClientIp.resolve(request(address.isEmpty() ? null : address, "5"))).isEqualTo("127.0.0.1");
    }

    @Test
    void anAddressOfSevenCharactersIsKept() {
        assertThat(ClientIp.resolve(request(null, "1.1.1.1"))).isEqualTo("1.1.1.1");
    }

    @Test
    void aLongValueIsCutTo45Characters() {
        String longValue = "2001:0db8:85a3:0000:0000:8a2e:0370:7334:extra:more:text";

        String resolved = ClientIp.resolve(request(longValue, "10.0.0.5"));

        assertThat(resolved).hasSize(45).isEqualTo(longValue.substring(0, 45));
    }
}
