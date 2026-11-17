package vn.giaodoan.identity.auth;

/**
 * Token truy cập vừa cấp.
 *
 * @param token            chuỗi JWT đã ký
 * @param expiresInSeconds số giây token còn sống kể từ lúc cấp (900)
 */
public record IssuedAccessToken(String token, long expiresInSeconds) {

    /** Che chuỗi JWT. */
    @Override
    public String toString() {
        return "IssuedAccessToken[token=***, expiresInSeconds=" + expiresInSeconds + "]";
    }
}
