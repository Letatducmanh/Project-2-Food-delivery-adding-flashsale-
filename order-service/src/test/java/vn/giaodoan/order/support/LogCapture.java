package vn.giaodoan.order.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;

import org.slf4j.LoggerFactory;

/**
 * Bắt mọi dòng tới logger gốc, gồm logger của Spring Kafka và Kafka client, kèm cả ngoại lệ (sao từ flashsale-service, tính năng 015, T002).
 */
public final class LogCapture implements AutoCloseable {

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    public LogCapture() {
        appender.start();
        root().addAppender(appender);
    }

    private static Logger root() {
        return (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    public String text() {
        StringBuilder all = new StringBuilder();
        for (ILoggingEvent event : new ArrayList<>(appender.list)) {
            all.append(event.getLevel()).append(' ').append(event.getLoggerName()).append(' ')
                    .append(event.getFormattedMessage()).append('\n');
            if (event.getThrowableProxy() != null) {
                all.append(ThrowableProxyUtil.asString(event.getThrowableProxy())).append('\n');
            }
        }
        return all.toString();
    }

    /**
     * Không có dữ liệu cá nhân và không có nội dung sự kiện. Spring Kafka chỉ in 100 ký tự đầu của payload nên phải tìm cả
     * dấu hiệu của payload ({@code payload=}, {@code "dishId"}), không chỉ giá trị đánh dấu.
     */
    public void assertNoPayload() {
        assertThat(text()).doesNotContain(FlashSaleEventFixtures.MARKS).doesNotContain("payload=").doesNotContain("\"dishId\"");
    }

    @Override
    public void close() {
        root().detachAppender(appender);
    }
}
