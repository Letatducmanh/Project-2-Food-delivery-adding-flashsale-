package vn.giaodoan.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Ký và kiểm chữ ký VNPay 2.1.0 (research.md D148). Khóa sinh ngẫu nhiên lúc chạy, không có hằng khóa nào trong mã test
 * (SC-010). Giá trị mong đợi tính bằng một bản cài đặt HMAC-SHA512 viết riêng ở đây bằng {@code javax.crypto}, không gọi
 * lại mã đang kiểm; chuỗi trước-khi-ký so nguyên văn và không chứa khóa.
 */
class VnpaySignerTest {

    private final String secret = UUID.randomUUID().toString();

    // ------------------------------------------------------------------ bản cài đặt độc lập (chỉ dùng trong test)

    private static String hmacSha512Hex(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Dựng chuỗi truy vấn đúng theo mô tả D148, viết riêng, không dùng mã đang kiểm. */
    private static String independentQuery(Map<String, String> params) {
        List<String> names = new ArrayList<>(params.keySet());
        Collections.sort(names);
        StringBuilder out = new StringBuilder();
        for (String name : names) {
            String value = params.get(name);
            if (name.equals("vnp_SecureHash") || name.equals("vnp_SecureHashType") || value == null || value.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append('&');
            }
            out.append(URLEncoder.encode(name, StandardCharsets.US_ASCII)).append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.US_ASCII));
        }
        return out.toString();
    }

    private static Map<String, String> payParams() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_TxnRef", "DH2612090001T1A2B3C4D");
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_Amount", "10500000");
        params.put("vnp_OrderInfo", "Thanh toan don hang DH2612090001");
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_CreateDate", "20261209150311");
        params.put("vnp_ReturnUrl", "http://localhost:5173/thanh-toan/ket-qua");
        return params;
    }

    // ------------------------------------------------------------------ họ chuỗi truy vấn

    @Test
    void theQueryStringIsSortedEncodedAndJoinedWithAmpersands() {
        String expected = "vnp_Amount=10500000&vnp_Command=pay&vnp_CreateDate=20261209150311&vnp_CurrCode=VND"
                + "&vnp_OrderInfo=Thanh+toan+don+hang+DH2612090001"
                + "&vnp_ReturnUrl=http%3A%2F%2Flocalhost%3A5173%2Fthanh-toan%2Fket-qua"
                + "&vnp_TxnRef=DH2612090001T1A2B3C4D&vnp_Version=2.1.0";

        String query = VnpaySigner.queryString(payParams());

        assertThat(query).isEqualTo(expected);
        assertThat(query).doesNotContain(secret);
    }

    @Test
    void theSignatureIsTheLowercaseHexHmacSha512OfTheQueryString() {
        Map<String, String> params = payParams();

        String signature = VnpaySigner.sign(params, secret);

        assertThat(signature).hasSize(128).matches("[0-9a-f]{128}");
        assertThat(signature).isEqualTo(hmacSha512Hex(secret, independentQuery(params)));
    }

    @Test
    void theSecureHashFieldsAreLeftOutOfTheSignedString() {
        Map<String, String> params = payParams();
        String plain = VnpaySigner.sign(params, secret);

        params.put("vnp_SecureHash", "ffff");
        params.put("vnp_SecureHashType", "HmacSHA512");

        assertThat(VnpaySigner.queryString(params)).doesNotContain("vnp_SecureHash");
        assertThat(VnpaySigner.sign(params, secret)).isEqualTo(plain);
    }

    @Test
    void nullAndEmptyValuesAreDropped() {
        Map<String, String> params = payParams();
        String plain = VnpaySigner.queryString(params);

        params.put("vnp_BankCode", "");
        params.put("vnp_Locale", null);

        assertThat(VnpaySigner.queryString(params)).isEqualTo(plain);
        assertThat(VnpaySigner.sign(params, secret)).isEqualTo(VnpaySigner.sign(payParams(), secret));
    }

    @Test
    void anEmptyParameterMapSignsTheEmptyString() {
        assertThat(VnpaySigner.queryString(Map.of())).isEmpty();
        assertThat(VnpaySigner.sign(Map.of(), secret)).isEqualTo(hmacSha512Hex(secret, ""));
    }

    @Test
    void namesAndValuesAreBothEncodedAndASpaceBecomesAPlus() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_OrderInfo", "a b&c=d%e/f+g");
        params.put("vnp_Name With Space", "x y");

        assertThat(VnpaySigner.queryString(params))
                .isEqualTo("vnp_Name+With+Space=x+y&vnp_OrderInfo=a+b%26c%3Dd%25e%2Ff%2Bg");
    }

    @Test
    void vietnameseDiacriticsFollowTheJavaUrlEncoderWithUsAscii() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_OrderInfo", "Thanh toán đơn hàng số 1 — Phở Bò");

        String query = VnpaySigner.queryString(params);

        assertThat(query).isEqualTo(independentQuery(params));
        assertThat(query).matches("[\\x20-\\x7E]*").doesNotContain(" ");
        assertThat(VnpaySigner.sign(params, secret)).isEqualTo(hmacSha512Hex(secret, independentQuery(params)));
    }

    @Test
    void namesAreSortedByCharacterCodeNotByLocale() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_a", "1");
        params.put("vnp_B", "2");
        params.put("vnp_Z", "3");
        params.put("vnp_10", "4");

        // mã ký tự: chữ số < chữ hoa < chữ thường (so sánh theo locale sẽ cho thứ tự khác)
        assertThat(VnpaySigner.queryString(params)).isEqualTo("vnp_10=4&vnp_B=2&vnp_Z=3&vnp_a=1");
    }

    @Test
    void aShuffledInputGivesTheSameSignature() {
        Map<String, String> original = payParams();
        Map<String, String> reversed = new TreeMap<>(Collections.reverseOrder());
        reversed.putAll(original);
        List<String> names = new ArrayList<>(original.keySet());
        Collections.shuffle(names, new java.util.Random(7));
        Map<String, String> shuffled = new LinkedHashMap<>();
        names.forEach(name -> shuffled.put(name, original.get(name)));

        String expected = VnpaySigner.sign(original, secret);

        assertThat(VnpaySigner.sign(reversed, secret)).isEqualTo(expected);
        assertThat(VnpaySigner.sign(shuffled, secret)).isEqualTo(expected);
    }

    @Test
    void changingOneCharacterChangesTheSignature() {
        Map<String, String> params = payParams();
        String original = VnpaySigner.sign(params, secret);

        params.put("vnp_Amount", "10500001");
        assertThat(VnpaySigner.sign(params, secret)).isNotEqualTo(original);

        assertThat(VnpaySigner.sign(payParams(), secret + "x")).isNotEqualTo(original);
    }

    @Test
    void theSignedUrlAppendsTheSecureHashAfterTheQueryString() {
        Map<String, String> params = payParams();
        String base = "https://pay.example.test/paymentv2/vpcpay.html";

        String url = VnpaySigner.signedUrl(base, params, secret);

        assertThat(url).isEqualTo(base + "?" + independentQuery(params) + "&vnp_SecureHash="
                + hmacSha512Hex(secret, independentQuery(params)));
        assertThat(url).doesNotContain(secret);
    }

    @Test
    void verifyAcceptsTheSignatureOfTheSameParameters() {
        Map<String, String> received = payParams();
        received.put("vnp_SecureHash", hmacSha512Hex(secret, independentQuery(received)));

        assertThat(VnpaySigner.verify(received, secret)).isTrue();
    }

    @Test
    void verifyIgnoresTheCaseOfTheHexSignature() {
        Map<String, String> received = payParams();
        received.put("vnp_SecureHash", hmacSha512Hex(secret, independentQuery(received)).toUpperCase());

        assertThat(VnpaySigner.verify(received, secret)).isTrue();
    }

    @Test
    void verifyRejectsATamperedParameterAndAWrongKey() {
        Map<String, String> received = payParams();
        received.put("vnp_SecureHash", hmacSha512Hex(secret, independentQuery(received)));

        Map<String, String> tampered = new LinkedHashMap<>(received);
        tampered.put("vnp_Amount", "100");
        assertThat(VnpaySigner.verify(tampered, secret)).isFalse();
        assertThat(VnpaySigner.verify(received, secret + "x")).isFalse();
    }

    @Test
    void verifyRejectsAMissingEmptyShortLongOrNonHexSignature() {
        Map<String, String> received = payParams();
        String good = hmacSha512Hex(secret, independentQuery(received));

        assertThat(VnpaySigner.verify(received, secret)).as("thiếu").isFalse();
        for (String bad : new String[] {"", "   ", good.substring(1), good + "0", "z".repeat(128)}) {
            Map<String, String> copy = new LinkedHashMap<>(received);
            copy.put("vnp_SecureHash", bad);
            assertThat(VnpaySigner.verify(copy, secret)).as("chữ ký sai: '%s'", bad).isFalse();
        }
    }

    @Test
    void verifyWithABlankKeyIsFalseAndSigningWithABlankKeyIsRefused() {
        Map<String, String> received = payParams();
        received.put("vnp_SecureHash", hmacSha512Hex(secret, independentQuery(received)));

        assertThat(VnpaySigner.verify(received, "")).isFalse();
        assertThat(VnpaySigner.verify(received, null)).isFalse();
        assertThatThrownBy(() -> VnpaySigner.sign(received, "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VnpaySigner.sign(received, null)).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ họ chuỗi nối bằng '|'

    @Test
    void thePipeStringJoinsValuesInOrderAndTurnsNullIntoEmpty() {
        List<String> values = Arrays.asList("REQ1", "2.1.0", "refund", null, "02", "", "x");

        String joined = VnpaySigner.pipeString(values);

        assertThat(joined).isEqualTo("REQ1|2.1.0|refund||02||x").doesNotContain(secret);
    }

    @Test
    void thePipeSignatureIsTheLowercaseHexHmacSha512OfTheJoinedString() {
        List<String> values = Arrays.asList("REQ1", "2.1.0", "refund", "TMN", "02", "DH2612090001T1", "10500000", null,
                "20261209150311", "system", "20261209160000", "127.0.0.1", "Hoan tien don hang DH2612090001");

        String signature = VnpaySigner.signPipe(values, secret);

        assertThat(signature).matches("[0-9a-f]{128}");
        assertThat(signature).isEqualTo(hmacSha512Hex(secret,
                "REQ1|2.1.0|refund|TMN|02|DH2612090001T1|10500000||20261209150311|system|20261209160000|127.0.0.1"
                        + "|Hoan tien don hang DH2612090001"));
    }

    @Test
    void thePipeSignatureDependsOnTheOrderOfTheFields() {
        String ab = VnpaySigner.signPipe(List.of("a", "b"), secret);
        String ba = VnpaySigner.signPipe(List.of("b", "a"), secret);

        assertThat(ab).isNotEqualTo(ba);
    }

    @Test
    void thePipeStringIsNotUrlEncoded() {
        assertThat(VnpaySigner.pipeString(List.of("a b", "c&d", "é")))
                .isEqualTo("a b|c&d|é");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "abc", "zzzz"})
    void verifyPipeRejectsAnInvalidSignature(String signature) {
        assertThat(VnpaySigner.verifyPipe(List.of("a", "b"), signature, secret)).isFalse();
    }

    @Test
    void verifyPipeAcceptsTheRightSignatureIgnoringCaseAndRejectsAChangedValue() {
        List<String> values = Arrays.asList("r1", "pay", null, "x");
        String signature = hmacSha512Hex(secret, "r1|pay||x");

        assertThat(VnpaySigner.verifyPipe(values, signature, secret)).isTrue();
        assertThat(VnpaySigner.verifyPipe(values, signature.toUpperCase(), secret)).isTrue();
        assertThat(VnpaySigner.verifyPipe(Arrays.asList("r1", "pay", null, "y"), signature, secret)).isFalse();
        assertThat(VnpaySigner.verifyPipe(values, null, secret)).isFalse();
        assertThat(VnpaySigner.verifyPipe(values, signature, null)).isFalse();
    }
}
