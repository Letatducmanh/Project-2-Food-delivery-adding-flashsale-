package vn.giaodoan.payment.gateway;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import feign.Logger;
import feign.Request;
import feign.Retryer;
import feign.Util;
import feign.codec.Decoder;
import feign.codec.Encoder;
import org.springframework.context.annotation.Bean;
import vn.giaodoan.payment.config.RefundProperties;

/**
 * Cấu hình riêng của {@link VnpayApiClient} (research.md D146, D153). Cố ý KHÔNG đánh dấu {@code @Configuration}: lớp này
 * chỉ áp cho client VNPay (qua {@code configuration = ...}), không nạp vào ngữ cảnh chung.
 *
 * <ul>
 *   <li>Không thử lại ({@link Retryer#NEVER_RETRY}): thử lại hoàn tiền là việc của bộ quét {@code RefundRetryScheduler},
 *       có đếm {@code retry_count}; Feign tự thử lại sẽ làm sai số lần gọi (SC-005).</li>
 *   <li>Không ghi log yêu cầu và phản hồi ({@link Logger.Level#NONE}): thân yêu cầu có mã đối tác và chữ ký.</li>
 *   <li>Hạn chờ nối và đọc lấy từ {@code app.payment.refund.*}.</li>
 *   <li>Bộ mã hóa và giải mã riêng ghi và đọc thẳng chuỗi JSON, KHÔNG qua {@code SpringEncoder} và bộ chuyển đổi thông điệp
 *       của Spring: các lớp đó ghi nguyên thân yêu cầu (mã đối tác, chữ ký) ở mức log {@code DEBUG}; test
 *       {@code VnpayPaymentGatewayTest.nothingSecretIsWrittenToTheLogAtDebugLevel} đã bắt được lỗi này.</li>
 * </ul>
 */
class VnpayFeignConfiguration {

    @Bean
    Retryer vnpayRetryer() {
        return Retryer.NEVER_RETRY;
    }

    @Bean
    Logger.Level vnpayLoggerLevel() {
        return Logger.Level.NONE;
    }

    @Bean
    Encoder vnpayEncoder() {
        return (object, bodyType, template) -> template.body(String.valueOf(object));
    }

    @Bean
    Decoder vnpayDecoder() {
        return (response, type) -> {
            if (response.body() == null) {
                return null;
            }
            try (Reader reader = response.body().asReader(StandardCharsets.UTF_8)) {
                return Util.toString(reader);
            } catch (IOException e) {
                throw new feign.codec.DecodeException(response.status(), "Không đọc được thân phản hồi", response.request(), e);
            }
        };
    }

    @Bean
    Request.Options vnpayRequestOptions(RefundProperties refund) {
        return new Request.Options(refund.connectTimeout(), refund.readTimeout(), false);
    }
}
