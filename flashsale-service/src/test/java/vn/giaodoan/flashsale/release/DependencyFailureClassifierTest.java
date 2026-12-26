package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import io.lettuce.core.RedisBusyException;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisLoadingException;

/** Lỗi nào là "phụ thuộc tạm thời không dùng được" (tính năng 015, T047; research.md D232, D244; FR-209). */
class DependencyFailureClassifierTest {

    static Stream<Arguments> redisFailures() {
        return Stream.of(
                Arguments.of("không nối được", new RedisConnectionFailureException("x"), true),
                Arguments.of("hết giờ", new QueryTimeoutException("x"), true),
                Arguments.of("kết nối đóng giữa chừng", redis(new RedisException("Connection closed")), true),
                Arguments.of("kết nối bị đặt lại", redis(new IOException("Connection reset by peer")), true),
                Arguments.of("Redis đang nạp dữ liệu", redis(new RedisLoadingException("LOADING x")), true),
                Arguments.of("Redis bận vì script khác", redis(new RedisBusyException("BUSY x")), true),
                Arguments.of("sai kiểu khóa", redis(new RedisCommandExecutionException("WRONGTYPE x")), false),
                Arguments.of("script lỗi", redis(new RedisCommandExecutionException("ERR user_script:1")), false),
                Arguments.of("không có nguyên nhân", new RedisSystemException("x", null), false),
                Arguments.of("lỗi lập trình", new IllegalStateException("x"), false));
    }

    static Stream<Arguments> databaseFailures() {
        return Stream.of(
                Arguments.of("không mở được giao dịch", new CannotCreateTransactionException("x"), true),
                Arguments.of("không lấy được kết nối", new CannotGetJdbcConnectionException("x"), true),
                Arguments.of("pool cạn", wrapped(new SQLTransientConnectionException("x")), true),
                Arguments.of("08006", sql("08006"), true),
                Arguments.of("08001", sql("08001"), true),
                Arguments.of("08003", sql("08003"), true),
                Arguments.of("57P01", sql("57P01"), true),
                Arguments.of("57P03", sql("57P03"), true),
                Arguments.of("rollback hỏng sau khi mất kết nối", rollbackAfter(sql("08006")), true),
                Arguments.of("57014 hủy câu lệnh", sql("57014"), false),
                Arguments.of("23514 vi phạm CHECK", new DataIntegrityViolationException("x", state("23514")), false),
                Arguments.of("40P01 khóa chết", sql("40P01"), false),
                Arguments.of("55P03 không lấy được khóa", sql("55P03"), false),
                Arguments.of("SQLException không mã", sql(null), false),
                Arguments.of("rollback hỏng sau lỗi khác", rollbackAfter(sql("23514")), false),
                Arguments.of("lỗi lập trình", new IllegalStateException("x"), false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("redisFailures")
    void redisFailuresAreClassified(String name, Throwable failure, boolean unavailable) {
        assertThat(DependencyFailureClassifier.isRedisUnavailable(failure)).isEqualTo(unavailable);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("databaseFailures")
    void databaseFailuresAreClassified(String name, Throwable failure, boolean unavailable) {
        assertThat(DependencyFailureClassifier.isDatabaseUnavailable(failure)).isEqualTo(unavailable);
    }

    private static RedisSystemException redis(Throwable cause) {
        return new RedisSystemException("Error in execution", cause);
    }

    private static SQLException state(String sqlState) {
        return new SQLException("x", sqlState);
    }

    private static RuntimeException wrapped(Throwable cause) {
        return new DataAccessResourceFailureException("x", cause);
    }

    private static RuntimeException sql(String sqlState) {
        return new IllegalStateException("x", state(sqlState));
    }

    /** Spring giữ lỗi gốc ở {@code applicationException}; nguyên nhân là lỗi của chính lần rollback. */
    private static RuntimeException rollbackAfter(Throwable original) {
        TransactionSystemException failure = new TransactionSystemException("Could not roll back",
                new SQLException("Connection is closed"));
        failure.initApplicationException(original);
        return failure;
    }
}
