package vn.giaodoan.restaurant.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Số phiên bản {@code v} của phong bì đệm theo loại khóa (tính năng 007, research.md D72): chi tiết quán {@code v = 2}
 * (thêm {@code hasLogo}, {@code hasCover}, {@code description}), thực đơn và danh sách loại hình giữ {@code v = 1}.
 * {@code CacheEnvelopeTest} (006) kiểm hàm tạo cũ và không bị sửa.
 */
class CacheEnvelopeVersionTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    record Sample(long id, String name) {
    }

    private static final TypeReference<Sample> SAMPLE = new TypeReference<>() {
    };
    private static final Sample VALUE = new Sample(7, "Phở");

    private static Optional<Sample> read(CacheEnvelope envelope, String value) {
        return envelope.unwrap(value, SAMPLE, sample -> sample.name() != null);
    }

    @Test
    void theOldConstructorStillWritesVersionOne() {
        assertThat(new CacheEnvelope(JSON).wrap(VALUE)).isEqualTo("{\"v\":1,\"data\":" + JSON.writeValueAsString(VALUE) + "}");
    }

    @Test
    void theVersionConstructorWritesTheGivenVersion() {
        assertThat(new CacheEnvelope(JSON, 2).wrap(VALUE))
                .isEqualTo("{\"v\":2,\"data\":" + JSON.writeValueAsString(VALUE) + "}");
        assertThat(new CacheEnvelope(JSON, 1).wrap(VALUE)).startsWith("{\"v\":1,");
    }

    @Test
    void aVersionTwoEnvelopeReadsItsOwnBytesBack() {
        CacheEnvelope two = new CacheEnvelope(JSON, 2);

        assertThat(read(two, two.wrap(VALUE))).contains(VALUE);
    }

    @Test
    void aVersionTwoEnvelopeTreatsAVersionOneValueAsBrokenAndViceVersa() {
        CacheEnvelope one = new CacheEnvelope(JSON);
        CacheEnvelope two = new CacheEnvelope(JSON, 2);

        assertThat(read(two, one.wrap(VALUE))).isEmpty();
        assertThat(read(one, two.wrap(VALUE))).isEmpty();
    }

    @Test
    void theDetailKeyUsesVersionTwoAndEveryOtherKindKeepsVersionOne() {
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.detail(5))).isEqualTo(2);
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.menu(5))).isEqualTo(1);
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.generation(5))).isEqualTo(1);
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.CUISINE_TYPES)).isEqualTo(1);
    }

    @Test
    void theVersionDoesNotDependOnTheRestaurantNumber() {
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.detail(1))).isEqualTo(2);
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.detail(Long.MAX_VALUE))).isEqualTo(2);
        assertThat(PublicCacheKeys.envelopeVersion(PublicCacheKeys.menu(Long.MAX_VALUE))).isEqualTo(1);
    }
}
