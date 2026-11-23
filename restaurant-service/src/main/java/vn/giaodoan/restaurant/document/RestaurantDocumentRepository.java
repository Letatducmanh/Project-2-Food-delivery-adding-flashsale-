package vn.giaodoan.restaurant.document;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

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
}
