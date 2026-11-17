package vn.giaodoan.identity.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Token làm mới: 32 byte ngẫu nhiên, Base64URL không đệm; chỉ lưu SHA-256 hex (research.md D3). */
class RefreshTokenGeneratorTest {

    private final RefreshTokenGenerator generator = new RefreshTokenGenerator();

    @Test
    void tokenIs43UrlSafeCharactersFrom32Bytes() {
        String token = generator.generate();

        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
    }

    @Test
    void thousandTokensAreDistinct() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            tokens.add(generator.generate());
        }

        assertThat(tokens).hasSize(1000);
    }

    @Test
    void hashIs64LowerCaseHexAndStable() {
        String token = generator.generate();

        String hash = generator.hash(token);

        assertThat(hash).matches("[0-9a-f]{64}").isNotEqualTo(token);
        assertThat(generator.hash(token)).isEqualTo(hash);
        assertThat(generator.hash(generator.generate())).isNotEqualTo(hash);
    }

    @Test
    void hashIsStandardSha256() {
        // SHA-256("abc") theo FIPS 180-2
        assertThat(generator.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
