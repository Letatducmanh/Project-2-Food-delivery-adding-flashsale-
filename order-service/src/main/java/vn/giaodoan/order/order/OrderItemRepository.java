package vn.giaodoan.order.order;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    List<OrderItem> findByOrderIdOrderByIdAsc(long orderId);

    /** Tổng số lượng món của mỗi đơn trong {@code orderIds}: mỗi phần tử là {@code [orderId, tổng]}. */
    @Query("SELECT i.orderId, SUM(i.quantity) FROM OrderItem i WHERE i.orderId IN :orderIds GROUP BY i.orderId")
    List<Object[]> sumQuantities(Collection<Long> orderIds);
}
