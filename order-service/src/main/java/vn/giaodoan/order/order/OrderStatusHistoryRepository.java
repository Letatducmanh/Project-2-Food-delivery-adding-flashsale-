package vn.giaodoan.order.order;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, Long> {

    /** Dòng thời gian theo {@code created_at, id} tăng dần (data-model.md mục 1.3). */
    List<OrderStatusHistory> findByOrderIdOrderByCreatedAtAscIdAsc(long orderId);
}
