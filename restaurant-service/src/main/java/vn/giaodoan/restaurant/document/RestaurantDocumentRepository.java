package vn.giaodoan.restaurant.document;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantDocumentRepository extends JpaRepository<RestaurantDocument, Long> {

    /** Giấy hiển thị cho chủ quán và Admin: mọi dòng trừ {@code SUPERSEDED}, theo loại rồi mới nhất trước. */
    List<RestaurantDocument> findByRestaurantIdAndStatusNotOrderByDocTypeAscUploadedAtDesc(Long restaurantId,
            DocumentStatus excluded);

    /** Giấy theo cặp {@code (id, restaurantId)}: không khớp nghĩa là không thuộc quán đó (cùng phản hồi "không tìm thấy"). */
    Optional<RestaurantDocument> findByIdAndRestaurantId(Long id, Long restaurantId);

    /** Mọi dòng (kể cả {@code SUPERSEDED}) của một loại giấy, để áp quy tắc giấy hiện hành. */
    List<RestaurantDocument> findByRestaurantIdAndDocType(Long restaurantId, DocumentType docType);

    /** Mọi dòng (kể cả {@code SUPERSEDED}) của một nhà hàng, để áp quy tắc giấy hiện hành cho cả hai loại. */
    List<RestaurantDocument> findByRestaurantId(Long restaurantId);

    /**
     * Đếm giấy không {@code SUPERSEDED} theo (nhà hàng, trạng thái) cho NHIỀU nhà hàng bằng MỘT truy vấn gộp
     * ({@code GROUP BY}), dùng cho hàng chờ của Admin (tránh N+1).
     */
    @Query("select new vn.giaodoan.restaurant.document.DocumentStatusCount(d.restaurantId, d.status, count(d)) "
            + "from RestaurantDocument d where d.restaurantId in :restaurantIds and d.status <> :excluded "
            + "group by d.restaurantId, d.status")
    List<DocumentStatusCount> countByRestaurantIdsAndStatus(@Param("restaurantIds") Collection<Long> restaurantIds,
            @Param("excluded") DocumentStatus excluded);

    /**
     * Trang các quán {@code APPROVED} có ít nhất một giấy {@code PENDING}, nhóm theo quán, sắp theo thời điểm tải lên
     * sớm nhất của giấy chờ rồi {@code id} quán (contracts mục 10; dùng {@code idx_restaurant_documents_pending}). Thứ tự
     * nằm trong truy vấn nên {@code Pageable} phải không kèm {@code Sort}. Chỉ đọc, không khóa.
     */
    @Query(value = "select new vn.giaodoan.restaurant.document.PendingDocumentsRestaurant(r.id, r.name, r.ownerId, "
            + "min(d.uploadedAt)) from Restaurant r join RestaurantDocument d on d.restaurantId = r.id "
            + "where r.approvalStatus = vn.giaodoan.restaurant.restaurant.ApprovalStatus.APPROVED "
            + "and d.status = vn.giaodoan.restaurant.document.DocumentStatus.PENDING "
            + "group by r.id, r.name, r.ownerId order by min(d.uploadedAt), r.id",
            countQuery = "select count(distinct r.id) from Restaurant r join RestaurantDocument d "
                    + "on d.restaurantId = r.id "
                    + "where r.approvalStatus = vn.giaodoan.restaurant.restaurant.ApprovalStatus.APPROVED "
                    + "and d.status = vn.giaodoan.restaurant.document.DocumentStatus.PENDING")
    Page<PendingDocumentsRestaurant> findRestaurantsWithPendingDocuments(Pageable pageable);

    /** Mọi giấy {@code PENDING} của các quán trong trang bằng MỘT truy vấn (tránh N+1), cũ nhất trước. */
    List<RestaurantDocument> findByRestaurantIdInAndStatusOrderByUploadedAtAscIdAsc(Collection<Long> restaurantIds,
            DocumentStatus status);
}
