package vn.giaodoan.flashsale.item;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy vấn đăng ký món (research.md D200, D203): theo phiên, theo Merchant. */
public interface FlashSaleItemRepository extends JpaRepository<FlashSaleItem, Long> {

    boolean existsBySessionIdAndDishId(Long sessionId, Long dishId);

    Page<FlashSaleItem> findBySessionId(Long sessionId, Pageable pageable);

    Page<FlashSaleItem> findBySessionIdAndStatus(Long sessionId, ItemStatus status, Pageable pageable);

    Page<FlashSaleItem> findByMerchantId(Long merchantId, Pageable pageable);

    Page<FlashSaleItem> findByMerchantIdAndSessionId(Long merchantId, Long sessionId, Pageable pageable);
}
