package vn.giaodoan.restaurant.restaurant;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

    Optional<Restaurant> findByOwnerId(Long ownerId);

    /**
     * Hàng chờ của Admin: chỉ nhà hàng ở trạng thái đã cho, sắp theo thời điểm gửi lần đầu ({@code created_at}) rồi
     * {@code id} (FR-028); dùng {@code idx_restaurants_approval_created}. Phân trang bằng {@code Pageable} không kèm
     * {@code Sort} (thứ tự đã nằm trong tên phương thức).
     */
    Page<Restaurant> findByApprovalStatusOrderByCreatedAtAscIdAsc(ApprovalStatus approvalStatus, Pageable pageable);

    /**
     * Khóa dòng nhà hàng ({@code SELECT ... FOR UPDATE}) trước khi đọc giấy tờ trong mọi thao tác ghi liên quan một
     * nhà hàng (D9). Chỉ dùng trong giao dịch.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Restaurant r where r.id = :id")
    Optional<Restaurant> findByIdForUpdate(@Param("id") Long id);

    /** Như {@link #findByIdForUpdate} nhưng tìm theo chủ quán (các đường {@code /restaurants/me}). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Restaurant r where r.ownerId = :ownerId")
    Optional<Restaurant> findByOwnerIdForUpdate(@Param("ownerId") Long ownerId);
}
