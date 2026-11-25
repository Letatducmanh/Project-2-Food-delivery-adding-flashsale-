package vn.giaodoan.restaurant.cuisine;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CuisineTypeRepository extends JpaRepository<CuisineType, Short> {

    /** Danh sách công khai: chỉ loại đang hoạt động, theo thứ tự hiển thị (FR-001). */
    List<CuisineType> findByActiveTrueOrderByDisplayOrderAsc();

    /** Các loại đang hoạt động trong tập mã đã chọn; thiếu phần tử nghĩa là có mã không tồn tại hoặc không hoạt động. */
    List<CuisineType> findAllByIdInAndActiveTrue(Collection<Short> ids);
}
