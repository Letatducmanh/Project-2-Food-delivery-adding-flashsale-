package vn.giaodoan.flashsale.session;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy vấn phiên (research.md D201). Khung giờ là nửa khoảng nên so bằng {@code <} và {@code >}, không {@code <=}. */
public interface FlashSaleSessionRepository extends JpaRepository<FlashSaleSession, Long> {

    Page<FlashSaleSession> findByStatus(SessionStatus status, Pageable pageable);

    /** Đường công khai (D200): mọi phiên ở một trạng thái, theo giờ bắt đầu tăng dần (dùng idx_flash_sale_sessions_status_start). */
    List<FlashSaleSession> findByStatusOrderByStartAtAscIdAsc(SessionStatus status);

    /** Như trên nhưng chỉ {@code pageable.getPageSize()} phiên đầu, KHÔNG đếm tổng (kiểu trả về là danh sách). */
    List<FlashSaleSession> findByStatusOrderByStartAtAscIdAsc(SessionStatus status, Pageable pageable);

    /** Phiên chưa hủy có khung giờ giao với {@code [start, end)}; phiên đầu tiên theo giờ bắt đầu đứng đầu. */
    @Query("""
            select s from FlashSaleSession s
            where s.status <> vn.giaodoan.flashsale.session.SessionStatus.CANCELLED
              and s.startAt < :end and s.endAt > :start
            order by s.startAt, s.id""")
    List<FlashSaleSession> findOverlapping(@Param("start") Instant start, @Param("end") Instant end, Pageable limit);

    /** Như {@link #findOverlapping} nhưng bỏ qua chính phiên {@code selfId} (sửa phiên không tự chồng với mình). */
    @Query("""
            select s from FlashSaleSession s
            where s.status <> vn.giaodoan.flashsale.session.SessionStatus.CANCELLED
              and s.id <> :selfId
              and s.startAt < :end and s.endAt > :start
            order by s.startAt, s.id""")
    List<FlashSaleSession> findOverlappingExcluding(@Param("start") Instant start, @Param("end") Instant end,
            @Param("selfId") long selfId, Pageable limit);
}
