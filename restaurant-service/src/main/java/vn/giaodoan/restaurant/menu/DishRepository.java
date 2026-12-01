package vn.giaodoan.restaurant.menu;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DishRepository extends JpaRepository<Dish, Long> {

    /**
     * Khóa dòng món ({@code SELECT ... FOR UPDATE}) trước khi đọc trạng thái trong mọi thao tác ghi một món (D30). Người
     * đến sau, sau khi lấy được khóa, đọc trạng thái mới. Chỉ dùng trong giao dịch. Không lọc xóa mềm: tầng gọi kiểm
     * {@code deletedAt} và quyền sở hữu.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Dish d where d.id = :id")
    Optional<Dish> findByIdForUpdate(@Param("id") Long id);

    /** Món chưa xóa mềm theo mã (đọc, không khóa). */
    Optional<Dish> findByIdAndDeletedAtIsNull(Long id);

    /** Món chưa xóa mềm theo cặp {@code (id, restaurantId)}: không khớp nghĩa là không thuộc quán đó. */
    Optional<Dish> findByIdAndRestaurantIdAndDeletedAtIsNull(Long id, Long restaurantId);

    /** Danh sách món của một quán (FR-016): chưa xóa mềm, {@code id} tăng dần (D27). {@code Pageable} không kèm Sort. */
    Page<Dish> findByRestaurantIdAndDeletedAtIsNullOrderByIdAsc(Long restaurantId, Pageable pageable);

    /**
     * Như {@link #findByRestaurantIdAndDeletedAtIsNullOrderByIdAsc} nhưng chỉ một trạng thái duyệt (FR-027a, danh sách
     * theo quán của Admin).
     */
    Page<Dish> findByRestaurantIdAndApprovalStatusAndDeletedAtIsNullOrderByIdAsc(Long restaurantId,
            DishStatus approvalStatus, Pageable pageable);

    /** Ảnh công khai (FR-037a): chỉ món {@code APPROVED} chưa xóa mềm; theo khóa chính. */
    @Query("select d from Dish d where d.id = :id and d.approvalStatus = vn.giaodoan.restaurant.menu.DishStatus.APPROVED "
            + "and d.deletedAt is null")
    Optional<Dish> findPublicById(@Param("id") Long id);

    /**
     * Hàng chờ món của Admin (FR-026): chỉ món {@code PENDING} chưa xóa mềm của mọi quán, gửi sớm nhất trước
     * ({@code submitted_at} rồi {@code id}); dùng {@code idx_dishes_pending_queue} của V3. Không xét trạng thái quán.
     * {@code Pageable} không kèm {@code Sort} (thứ tự đã nằm trong câu truy vấn).
     */
    @Query(value = "select new vn.giaodoan.restaurant.menu.PendingDishRow(d.id, d.name, d.price, r.id, r.name, "
            + "d.submittedAt, d.resubmitted) from Dish d join Restaurant r on r.id = d.restaurantId "
            + "where d.approvalStatus = vn.giaodoan.restaurant.menu.DishStatus.PENDING and d.deletedAt is null "
            + "order by d.submittedAt asc, d.id asc",
            countQuery = "select count(d) from Dish d where d.approvalStatus = "
                    + "vn.giaodoan.restaurant.menu.DishStatus.PENDING and d.deletedAt is null")
    Page<PendingDishRow> findPendingQueue(Pageable pageable);

    /** Chi tiết cho Admin (FR-027): món chưa xóa mềm theo mã, mọi trạng thái, kèm quán chứa món. */
    @Query("select new vn.giaodoan.restaurant.menu.DishWithRestaurant(d, r) from Dish d "
            + "join Restaurant r on r.id = d.restaurantId where d.id = :id and d.deletedAt is null")
    Optional<DishWithRestaurant> findWithRestaurant(@Param("id") Long id);
}
