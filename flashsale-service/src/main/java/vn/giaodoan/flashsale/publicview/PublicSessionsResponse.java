package vn.giaodoan.flashsale.publicview;

import java.time.Instant;
import java.util.List;

/** Thân phản hồi {@code GET /sessions}: giờ máy chủ (để giao diện căn đồng hồ đếm ngược) và danh sách phiên. */
public record PublicSessionsResponse(Instant serverTime, List<PublicSession> sessions) {
}
