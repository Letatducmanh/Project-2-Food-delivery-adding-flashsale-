package vn.giaodoan.flashsale.outbox;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Chỉ {@code save}; bộ phát (014) dùng {@link OutboxRelayRepository}. */
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
}
