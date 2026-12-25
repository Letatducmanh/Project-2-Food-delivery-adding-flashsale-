package vn.giaodoan.flashsale.config;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.flashsale.*} (tính năng 013, research.md D191, D194, D200, D204; FR-301). Giá trị sai làm service
 * không khởi động; mặc định là các giá trị sinh viên đã duyệt (2026-12-20).
 *
 * @param lifecycle  bộ lập lịch mở, đóng và nạp phiên
 * @param publicView đường công khai {@code GET /sessions} (khóa cấu hình {@code public})
 * @param paging     phân trang của danh sách Admin và Merchant (FR-101)
 * @param purchase   đường mua (tính năng 014)
 */
@ConfigurationProperties("app.flashsale")
@Validated
public record FlashSaleProperties(
        @DefaultValue Lifecycle lifecycle,
        @Name("public") @DefaultValue PublicView publicView,
        @DefaultValue Paging paging,
        @DefaultValue Purchase purchase) {

    /**
     * Đường mua (tính năng 014, research.md D218, D219; FR-108, FR-401).
     *
     * @param hold          thời hạn giữ chỗ H (mặc định 5 phút); phải dương
     * @param maxConcurrent số yêu cầu mua xử lý đồng thời mỗi bản (Bulkhead, không chờ; mặc định 20); phải từ 1
     * @param readback      phép đọc lại lượt giữ sau khi giao dịch lỗi (D210, D211)
     */
    public record Purchase(
            @DefaultValue("5m") @NotNull Duration hold,
            @DefaultValue("20") int maxConcurrent,
            @DefaultValue Readback readback) {

        public Purchase {
            if (hold != null && (hold.isNegative() || hold.isZero())) {
                throw new IllegalArgumentException("app.flashsale.purchase.hold phải dương");
            }
            if (maxConcurrent < 1) {
                throw new IllegalArgumentException("app.flashsale.purchase.max-concurrent phải từ 1");
            }
        }

        /**
         * @param lockTimeout thời gian chờ khóa dòng suất bán khi đọc lại (mặc định 1 giây); phải dương
         * @param attempts    số lần đọc lại tối đa (mặc định 2); phải từ 1
         * @param backoff     nghỉ giữa hai lần đọc lại (mặc định 100 ms); không âm
         */
        public record Readback(
                @DefaultValue("1s") @NotNull Duration lockTimeout,
                @DefaultValue("2") int attempts,
                @DefaultValue("100ms") @NotNull Duration backoff) {

            public Readback {
                if (lockTimeout != null && (lockTimeout.isNegative() || lockTimeout.isZero())) {
                    throw new IllegalArgumentException("app.flashsale.purchase.readback.lock-timeout phải dương");
                }
                if (attempts < 1) {
                    throw new IllegalArgumentException("app.flashsale.purchase.readback.attempts phải từ 1");
                }
                if (backoff != null && backoff.isNegative()) {
                    throw new IllegalArgumentException("app.flashsale.purchase.readback.backoff không được âm");
                }
            }
        }
    }

    /**
     * @param enabled         bật bộ lập lịch (mặc định bật; profile test tắt, test gọi {@code runOnce} trực tiếp)
     * @param interval        khoảng nghỉ giữa hai lượt quét (mặc định 5 giây); phải dương
     * @param preloadWindow   cửa sổ nạp trước giờ bắt đầu (mặc định 5 phút); phải dương
     * @param batchSize       số phiên tối đa mỗi bước mỗi lượt (mặc định 20); phải từ 1
     * @param lookupBatchSize số mã món tối đa mỗi lời gọi {@code order-lookup} khi nạp (mặc định và tối đa 31, giới hạn
     *                        của đường đó: 32 mã trở lên bị trả {@code 400})
     * @param keyTtlAfterEnd  thời gian khóa Redis còn sống sau giờ kết thúc của phiên (mặc định 1 ngày); phải dương
     */
    public record Lifecycle(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("5s") @NotNull Duration interval,
            @DefaultValue("5m") @NotNull Duration preloadWindow,
            @DefaultValue("20") int batchSize,
            @DefaultValue("31") int lookupBatchSize,
            @DefaultValue("1d") @NotNull Duration keyTtlAfterEnd) {

        /** Giới hạn số mã của một lời gọi {@code order-lookup} (specs/008-order-service/contracts/restaurant-internal-api.md). */
        public static final int MAX_LOOKUP_BATCH_SIZE = 31;

        public Lifecycle {
            requirePositive(interval, "lifecycle.interval");
            requirePositive(preloadWindow, "lifecycle.preload-window");
            requirePositive(keyTtlAfterEnd, "lifecycle.key-ttl-after-end");
            if (batchSize < 1) {
                throw new IllegalArgumentException("app.flashsale.lifecycle.batch-size phải từ 1");
            }
            if (lookupBatchSize < 1 || lookupBatchSize > MAX_LOOKUP_BATCH_SIZE) {
                throw new IllegalArgumentException(
                        "app.flashsale.lifecycle.lookup-batch-size phải từ 1 đến " + MAX_LOOKUP_BATCH_SIZE);
            }
        }

        private static void requirePositive(Duration value, String name) {
            if (value != null && (value.isNegative() || value.isZero())) {
                throw new IllegalArgumentException("app.flashsale." + name + " phải dương");
            }
        }
    }

    /**
     * @param scheduledLimit số phiên {@code SCHEDULED} tối đa trả cho khách ở đường công khai (mặc định 10; từ 1 đến 50)
     */
    public record PublicView(@DefaultValue("10") int scheduledLimit) {

        public PublicView {
            if (scheduledLimit < 1 || scheduledLimit > 50) {
                throw new IllegalArgumentException("app.flashsale.public.scheduled-limit phải từ 1 đến 50");
            }
        }
    }

    /**
     * @param defaultSize kích thước trang mặc định (mặc định 20); phải từ 1 và không vượt {@code maxSize}
     * @param maxSize     kích thước trang tối đa (mặc định 100); phải từ 1
     */
    public record Paging(@DefaultValue("20") int defaultSize, @DefaultValue("100") int maxSize) {

        public Paging {
            if (defaultSize < 1) {
                throw new IllegalArgumentException("app.flashsale.paging.default-size phải từ 1");
            }
            if (maxSize < 1) {
                throw new IllegalArgumentException("app.flashsale.paging.max-size phải từ 1");
            }
            if (defaultSize > maxSize) {
                throw new IllegalArgumentException(
                        "app.flashsale.paging.default-size không được vượt app.flashsale.paging.max-size");
            }
        }
    }
}
