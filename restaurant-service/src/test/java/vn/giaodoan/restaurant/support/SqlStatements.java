package vn.giaodoan.restaurant.support;

import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

/**
 * Ghi lại câu lệnh SQL (qua {@code JdbcTemplate} hoặc Hibernate) mà service chạy trong lúc một đoạn test thực thi, đọc từ
 * log. Dùng để kiểm số câu lệnh của đường đọc công khai. Chỉ đúng khi trong lúc đó test không tự chạy SQL.
 */
public final class SqlStatements {

    private SqlStatements() {
    }

    /** Các câu lệnh chạy trong lúc {@code action} thực thi, danh sách {@code ?} trong {@code IN (...)} gộp thành một. */
    public static List<String> during(Runnable action) {
        Logger jdbc = (Logger) LoggerFactory.getLogger("org.springframework.jdbc.core.JdbcTemplate");
        Logger hibernate = (Logger) LoggerFactory.getLogger("org.hibernate.SQL");
        Level jdbcLevel = jdbc.getLevel();
        Level hibernateLevel = hibernate.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        jdbc.setLevel(Level.DEBUG);
        hibernate.setLevel(Level.DEBUG);
        jdbc.addAppender(appender);
        hibernate.addAppender(appender);
        try {
            action.run();
            return List.copyOf(appender.list).stream()
                    .filter(event -> event.getLoggerName().equals("org.hibernate.SQL")
                            || event.getFormattedMessage().startsWith("Executing prepared SQL statement"))
                    .map(event -> event.getFormattedMessage().replaceAll("\\(\\?(, \\?)*\\)", "(?)"))
                    .toList();
        } finally {
            jdbc.detachAppender(appender);
            hibernate.detachAppender(appender);
            jdbc.setLevel(jdbcLevel);
            hibernate.setLevel(hibernateLevel);
        }
    }
}
