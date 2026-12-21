package vn.giaodoan.flashsale.outbox;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Chỉ {@code save}: tính năng 013 không đọc, không phát, không xóa dòng outbox (bộ phát thuộc tính năng 014). */
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
}
