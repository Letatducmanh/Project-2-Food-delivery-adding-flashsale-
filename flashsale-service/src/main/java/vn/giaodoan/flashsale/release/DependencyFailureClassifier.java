package vn.giaodoan.flashsale.release;

import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.function.Predicate;

import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import io.lettuce.core.RedisBusyException;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisLoadingException;

/**
 * Lỗi nào chỉ là phụ thuộc tạm thời không dùng được, tức chờ rồi thử lại không giới hạn và không đưa thông điệp vào topic
 * thông điệp hỏng (tính năng 015, research.md D232, D244; FR-209).
 */
public final class DependencyFailureClassifier {

    private DependencyFailureClassifier() {
    }

    /**
     * CHỈ dùng cho lỗi của lời gọi Redis: {@link QueryTimeoutException} của cơ sở dữ liệu (câu lệnh bị hủy) không phải là
     * phụ thuộc không dùng được.
     */
    public static boolean isRedisUnavailable(Throwable failure) {
        if (anyCause(failure, cause -> cause instanceof RedisConnectionFailureException
                || cause instanceof QueryTimeoutException
                || cause instanceof RedisLoadingException
                || cause instanceof RedisBusyException)) {
            return true;
        }
        // Lỗi chạy lệnh khác (sai kiểu khóa, script lỗi): Redis vẫn dùng được
        if (anyCause(failure, RedisCommandExecutionException.class::isInstance)) {
            return false;
        }
        // Còn lại của Lettuce là lỗi đường truyền: kết nối đóng giữa chừng, lệnh bị từ chối vì đang mất kết nối
        return anyCause(failure, cause -> cause instanceof RedisException || cause instanceof IOException);
    }

    /** Không mở được giao dịch, không lấy được kết nối, hoặc SQLState nhóm {@code 08} (kết nối), {@code 57P} (máy chủ dừng). */
    public static boolean isDatabaseUnavailable(Throwable failure) {
        return anyCause(failure, cause -> cause instanceof CannotCreateTransactionException
                || cause instanceof CannotGetJdbcConnectionException
                || cause instanceof SQLTransientConnectionException
                || cause instanceof JDBCConnectionException
                || cause instanceof SQLException sql && lostConnection(sql.getSQLState()));
    }

    private static boolean lostConnection(String sqlState) {
        return sqlState != null && (sqlState.startsWith("08") || sqlState.startsWith("57P"));
    }

    /**
     * Duyệt chuỗi nguyên nhân. Khi rollback cũng hỏng, Spring giữ lỗi gốc ở {@code applicationException} chứ không ở
     * {@code cause}, nên phải xét cả nhánh đó.
     */
    private static boolean anyCause(Throwable failure, Predicate<Throwable> matches) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (matches.test(cause)) {
                return true;
            }
            if (cause instanceof TransactionSystemException system && system.getApplicationException() != null
                    && anyCause(system.getApplicationException(), matches)) {
                return true;
            }
        }
        return false;
    }
}
