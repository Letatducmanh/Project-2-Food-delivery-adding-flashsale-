package vn.giaodoan.restaurant.document;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantDocumentRepository extends JpaRepository<RestaurantDocument, Long> {

    /** Giấy hiển thị cho chủ quán và Admin: mọi dòng trừ {@code SUPERSEDED}, theo loại rồi mới nhất trước. */
    List<RestaurantDocument> findByRestaurantIdAndStatusNotOrderByDocTypeAscUploadedAtDesc(Long restaurantId,
            DocumentStatus excluded);

    /** Giấy theo cặp {@code (id, restaurantId)}: không khớp nghĩa là không thuộc quán đó (cùng phản hồi "không tìm thấy"). */
    Optional<RestaurantDocument> findByIdAndRestaurantId(Long id, Long restaurantId);

    /** Mọi dòng (kể cả {@code SUPERSEDED}) của một loại giấy, để áp quy tắc giấy hiện hành. */
    List<RestaurantDocument> findByRestaurantIdAndDocType(Long restaurantId, DocumentType docType);
}
