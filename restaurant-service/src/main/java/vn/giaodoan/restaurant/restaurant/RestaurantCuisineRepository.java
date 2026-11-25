package vn.giaodoan.restaurant.restaurant;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantCuisineRepository extends JpaRepository<RestaurantCuisine, RestaurantCuisineId> {

    List<RestaurantCuisine> findByRestaurantIdOrderByPositionAsc(Long restaurantId);

    /**
     * Xóa hàng loạt bằng truy vấn (không qua tập hợp thực thể), dùng khi đổi loại hình: xóa, flush, rồi thêm lại các
     * dòng mới (data-model.md mục 5). {@code flushAutomatically} đẩy các thay đổi đang chờ (ví dụ của
     * {@code Restaurant}) xuống DB trước; {@code clearAutomatically} bỏ các thực thể đã nạp để dòng thêm lại cùng khóa
     * không đụng thực thể cũ, nên đối tượng nạp trước đó bị tách ra: đặt xong thay đổi của {@code Restaurant} rồi mới gọi.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RestaurantCuisine rc where rc.restaurantId = :restaurantId")
    void deleteByRestaurantId(@Param("restaurantId") Long restaurantId);
}
