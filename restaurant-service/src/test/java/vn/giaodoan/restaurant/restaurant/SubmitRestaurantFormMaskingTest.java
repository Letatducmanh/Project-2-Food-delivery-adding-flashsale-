package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Che dữ liệu nhạy cảm trong {@code toString()} của record yêu cầu (converge vòng 1, F1; T098). Quy ước của tính năng:
 * bản ghi mang tệp hoặc dữ liệu nhạy cảm phải che trong {@code toString()} (T045), và {@code RestaurantLogLeakTest} yêu
 * cầu số điện thoại và địa chỉ đường chỉ được vào log ở dạng đã che. {@link UpdateRestaurantRequest#toString()} đã che
 * {@code phone} và {@code street} thành {@code [ẩn]}; {@link SubmitRestaurantForm#toString()} phải cùng định dạng (chỉ
 * che thêm tệp) để không ai có thể làm lộ hai trường này khi vô tình in cả biểu mẫu ra log.
 *
 * <p>Test thuần JUnit (không Spring, không Docker). Các ca (a) và (b) phải ĐỎ trước khi sửa
 * {@code SubmitRestaurantForm.toString()} (T099); ca đối chứng, (c) và (d) xanh ngay vì mô tả hành vi đang đúng.
 */
class SubmitRestaurantFormMaskingTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String PHONE_SPACED = "0901 234 567";
    private static final String PHONE_COMPACT = "0901234567";
    private static final String STREET = "12 Duong ZZQ-MASK-STREET";
    private static final String NAME = "Quan Kiem Thu Che Du Lieu";
    private static final String WARD = "Phuong Kiem Thu Ward";
    private static final String PROVINCE = "Tinh Kiem Thu Province";
    private static final String LICENSE_NAME = "gpkd-goc-bi-mat.pdf";
    private static final String CERTIFICATE_NAME = "attp-goc-bi-mat.png";
    private static final String FILE_MARKER = "NOI-DUNG-TEP-BI-MAT-";

    private static final byte[] LICENSE_BYTES = (FILE_MARKER + "GPKD").getBytes(StandardCharsets.US_ASCII);
    private static final byte[] CERTIFICATE_BYTES = (FILE_MARKER + "ATTP-DAI-HON").getBytes(StandardCharsets.US_ASCII);

    private static SubmitRestaurantForm form() {
        return new SubmitRestaurantForm(NAME, PHONE_SPACED, STREET, WARD, PROVINCE, 15000L,
                List.of((short) 2, (short) 1),
                new MockMultipartFile("businessLicense", LICENSE_NAME, "application/pdf", LICENSE_BYTES),
                new MockMultipartFile("foodSafetyCertificate", CERTIFICATE_NAME, "image/png", CERTIFICATE_BYTES));
    }

    private static UpdateRestaurantRequest update() {
        return new UpdateRestaurantRequest(JSON.readTree("3"), NAME, PHONE_SPACED, STREET, WARD, PROVINCE,
                JSON.readTree("15000"), JSON.readTree("[2,1]"));
    }

    // ----- (a) không lộ số điện thoại và địa chỉ đường -----

    @Test
    void submitFormToStringDoesNotShowThePhoneNumberOrTheStreet() {
        String text = form().toString();

        assertThat(text).as("toString() của SubmitRestaurantForm: " + text)
                .doesNotContain(PHONE_SPACED)
                .doesNotContain(PHONE_COMPACT)
                .doesNotContain(STREET);
    }

    // ----- (b) cùng định dạng che với UpdateRestaurantRequest -----

    @Test
    void submitFormToStringMasksPhoneAndStreetTheSameWayAsTheUpdateRequest() {
        String text = form().toString();

        assertThat(text).as("toString() của SubmitRestaurantForm: " + text)
                .contains("phone=[ẩn]")
                .contains("street=[ẩn]");
    }

    // ----- (c) các trường không nhạy cảm vẫn hiện, như UpdateRestaurantRequest -----

    @Test
    void submitFormToStringStillShowsTheNonSensitiveFields() {
        String text = form().toString();

        assertThat(text)
                .contains("name=" + NAME)
                .contains("ward=" + WARD)
                .contains("province=" + PROVINCE)
                .contains("deliveryFee=15000")
                .contains("cuisineIds=[2, 1]");
    }

    // ----- (d) tệp vẫn được che: chỉ dung lượng -----

    @Test
    void submitFormToStringStillHidesTheFilesAndShowsOnlyTheirSizes() {
        String text = form().toString();

        assertThat(text)
                .doesNotContain(LICENSE_NAME)
                .doesNotContain(CERTIFICATE_NAME)
                .doesNotContain(FILE_MARKER)
                .contains("businessLicense=" + LICENSE_BYTES.length + " byte")
                .contains("foodSafetyCertificate=" + CERTIFICATE_BYTES.length + " byte");
    }

    // ----- đối chứng dương: chính định dạng cần theo -----

    @Test
    void theUpdateRequestAlreadyMasksPhoneAndStreetSoTheCheckIsMeaningful() {
        String text = update().toString();

        assertThat(text)
                .doesNotContain(PHONE_SPACED)
                .doesNotContain(PHONE_COMPACT)
                .doesNotContain(STREET)
                .contains("phone=[ẩn]")
                .contains("street=[ẩn]")
                .contains("name=" + NAME)
                .contains("ward=" + WARD)
                .contains("province=" + PROVINCE);
    }
}
