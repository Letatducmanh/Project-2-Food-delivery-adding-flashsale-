package vn.giaodoan.flashsale.benchmark;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;

import com.github.dockerjava.api.model.Info;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleScripts;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Chương trình đo so sánh ba cách trừ kho (mục 5.4 của báo cáo). KHÔNG phải test của hệ thống: tên không kết thúc bằng
 * {@code Test} nên {@code mvnw test} không chạy; gọi riêng bằng {@code -Dtest=StockStrategyBenchmark}. Số vòng đo đổi được
 * bằng {@code -Dbench.rounds} (mặc định 30).
 *
 * <p>Đo trên hai bảng riêng {@code bench_items} và {@code bench_reservations} (không CHECK chống bán vượt, không ràng buộc
 * duy nhất theo khách) để ràng buộc của cơ sở dữ liệu không che kết quả của từng cách. Không đi qua {@code ReserveService}
 * vì Bulkhead và phần kiểm dữ liệu của nó làm sai phép so sánh.
 */
@TestPropertySource(properties = {
        "app.flashsale.purchase.readback.lock-timeout=30s",
        "spring.datasource.hikari.maximum-pool-size=30",
        "spring.datasource.hikari.connection-timeout=30000",
        "spring.data.redis.timeout=5s",
        "spring.data.redis.connect-timeout=5s"})
class StockStrategyBenchmark extends FlashSaleIntegrationTest {

    private static final int CUSTOMERS = 1000;
    private static final int SLOTS = 100;
    private static final int THREADS = 200;
    private static final int WARM_UP_ROUNDS = 5;
    private static final int ROUNDS = Integer.getInteger("bench.rounds", 30);

    /** Đủ 6 hoán vị của ba cách, để không cách nào luôn chạy ngay sau cùng một cách khác; vòng n dùng hoán vị (n - 1) % 6. */
    private static final List<List<Strategy>> ORDERS = List.of(
            List.of(Strategy.KHONG_KHOA, Strategy.KHOA_DONG, Strategy.LUA),
            List.of(Strategy.KHOA_DONG, Strategy.LUA, Strategy.KHONG_KHOA),
            List.of(Strategy.LUA, Strategy.KHONG_KHOA, Strategy.KHOA_DONG),
            List.of(Strategy.KHONG_KHOA, Strategy.LUA, Strategy.KHOA_DONG),
            List.of(Strategy.LUA, Strategy.KHOA_DONG, Strategy.KHONG_KHOA),
            List.of(Strategy.KHOA_DONG, Strategy.KHONG_KHOA, Strategy.LUA));

    private static final long LUA_RESERVED = 0;
    private static final long LUA_SOLD_OUT = 7;

    private static final String INSERT_RESERVATION = """
            INSERT INTO bench_reservations (id, item_id, customer_id, created_at) VALUES (?, ?, ?, now())""";

    private enum Strategy {
        KHONG_KHOA, KHOA_DONG, LUA
    }

    /** Món của một vòng; {@code redisId} chỉ có nghĩa với {@link Strategy#LUA} (mã trong các khóa {@code fs:*}). */
    private record Item(long benchId, long redisId) {
    }

    /** Một cách mua: {@code true} là mua được, {@code false} là hết suất, ngoại lệ là lỗi. */
    private interface Purchase {
        boolean buy(long customerId);
    }

    /** Số đo của một vòng; {@code p95SoldOutMs} là {@code null} khi vòng không có yêu cầu nào hết suất. */
    private record Round(int round, int position, Strategy strategy, int succeeded, int soldOut, int oversold,
            int soldQuantity, double elapsedMs, double requestsPerSecond, double p50Ms, double p95Ms, double maxMs,
            Double p95SucceededMs, Double p95SoldOutMs) {
    }

    /** Trung vị, nhỏ nhất, lớn nhất của một cột. */
    private record Spread(double median, double min, double max) {
    }

    private record Summary(Strategy strategy, Spread oversold, Spread requestsPerSecond, Spread p95Ms,
            Double p95SucceededMs, Double p95SoldOutMs, long roundsWithSoldOut) {
    }

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private FlashSaleProperties properties;

    private TransactionTemplate transactions;
    private ActiveSession session;
    private long nextDish = 1000;

    @Test
    void compareStockStrategies() throws Exception {
        assertThat(ROUNDS).as("bench.rounds").isPositive();
        // Như ReservationWriter: mức cô lập để mặc định. Đặt tường minh thì driver hỏi lại máy chủ ở MỖI giao dịch (thêm một
        // lượt đi về), nên chỉ kiểm một lần rằng mặc định đúng là READ COMMITTED.
        transactions = new TransactionTemplate(transactionManager);
        assertThat(transactions.<String>execute(tx -> jdbc.queryForObject("SHOW transaction_isolation", String.class)))
                .isEqualTo("read committed");
        createTables();
        session = activeSession();

        ZonedDateTime startedAt = ZonedDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        for (int round = 1; round <= WARM_UP_ROUNDS; round++) {
            runAllStrategies(round);
        }
        System.out.printf("Xong %d vong lam nong, bat dau do %d vong%n", WARM_UP_ROUNDS, ROUNDS);
        List<Round> results = new ArrayList<>();
        for (int round = 1; round <= ROUNDS; round++) {
            results.addAll(runAllStrategies(round));
        }
        Duration total = Duration.between(startedAt, ZonedDateTime.now());

        List<Summary> summaries = Arrays.stream(Strategy.values()).map(each -> summarize(each, results)).toList();
        Path root = repositoryRoot();
        Path output = Files.createDirectories(root.resolve("docs/so-sanh-tru-kho"));
        Files.writeString(output.resolve("ket-qua-tung-vong.csv"), csv(results));
        Files.writeString(output.resolve("ket-qua.md"), markdown(root, startedAt, total, summaries));
        String table = consoleTable(summaries);
        Files.writeString(output.resolve("bang-tong-hop.txt"), table);
        System.out.print(table);
    }

    // ---------------------------------------------------------------- ba cách trừ kho

    private Purchase purchaseOf(Strategy strategy, Item item) {
        return switch (strategy) {
            case KHONG_KHOA -> customer -> readThenWrite(item.benchId(), customer,
                    "SELECT sold_quantity FROM bench_items WHERE id = ?");
            case KHOA_DONG -> customer -> readThenWrite(item.benchId(), customer,
                    "SELECT sold_quantity FROM bench_items WHERE id = ? FOR UPDATE");
            case LUA -> customer -> reserveInRedisThenWrite(item, customer);
        };
    }

    /** Cách 1 và 2: chỉ khác nhau ở câu đọc. */
    private boolean readThenWrite(long itemId, long customerId, String select) {
        return transactions.execute(tx -> {
            int sold = jdbc.queryForObject(select, Integer.class, itemId);
            if (sold >= SLOTS) {
                return false;
            }
            jdbc.update("UPDATE bench_items SET sold_quantity = ? WHERE id = ?", sold + 1, itemId);
            jdbc.update(INSERT_RESERVATION, UUID.randomUUID(), itemId, customerId);
            return true;
        });
    }

    /** Cách 3: script {@code RESERVE} của hệ thống, cùng tham số với {@code ReserveService}. */
    private boolean reserveInRedisThenWrite(Item item, long customerId) {
        long id = item.redisId();
        Long code = redis.execute(FlashSaleScripts.RESERVE,
                List.of(FlashSaleKeys.item(id), FlashSaleKeys.stock(id), FlashSaleKeys.buyers(id)),
                "1", Long.toString(customerId), Long.toString(clock.instant().toEpochMilli()),
                Long.toString(properties.lifecycle().keyTtlAfterEnd().toMillis()));
        if (code != null && code == LUA_SOLD_OUT) {
            return false;
        }
        if (code == null || code != LUA_RESERVED) {
            throw new IllegalStateException("Mã trả lạ của script RESERVE: " + code);
        }
        transactions.executeWithoutResult(tx -> {
            jdbc.update("UPDATE bench_items SET sold_quantity = sold_quantity + 1 WHERE id = ?", item.benchId());
            jdbc.update(INSERT_RESERVATION, UUID.randomUUID(), item.benchId(), customerId);
        });
        return true;
    }

    // ---------------------------------------------------------------- chạy và kiểm một vòng

    private void createTables() {
        jdbc.execute("""
                CREATE TABLE bench_items (
                    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    total_quantity INTEGER NOT NULL,
                    sold_quantity  INTEGER NOT NULL)""");
        jdbc.execute("""
                CREATE TABLE bench_reservations (
                    id          UUID PRIMARY KEY,
                    item_id     BIGINT NOT NULL,
                    customer_id BIGINT NOT NULL,
                    created_at  TIMESTAMPTZ NOT NULL)""");
    }

    /** Ba cách chạy lần lượt, thứ tự theo {@link #ORDERS}: 123, 231, 312, 132, 321, 213, rồi lặp lại. */
    private List<Round> runAllStrategies(int round) throws Exception {
        List<Strategy> order = ORDERS.get((round - 1) % ORDERS.size());
        List<Round> results = new ArrayList<>();
        for (int position = 1; position <= order.size(); position++) {
            results.add(runRound(round, position, order.get(position - 1)));
        }
        return results;
    }

    private Round runRound(int round, int position, Strategy strategy) throws Exception {
        long benchId = jdbc.queryForObject(
                "INSERT INTO bench_items (total_quantity, sold_quantity) VALUES (?, 0) RETURNING id", Long.class, SLOTS);
        long redisId = strategy == Strategy.LUA ? loadedItem(session, nextDish++, SLOTS, 1, null) : 0;
        Item item = new Item(benchId, redisId);
        Purchase purchase = purchaseOf(strategy, item);

        Queue<Integer> requests = new ConcurrentLinkedQueue<>(IntStream.range(0, CUSTOMERS).boxed().toList());
        // mỗi yêu cầu ghi đúng một ô của mình; luồng chính chỉ đọc sau khi mọi luồng đã xong
        long[] latencies = new long[CUSTOMERS];
        long[] finishedAt = new long[CUSTOMERS];
        Boolean[] bought = new Boolean[CUSTOMERS];
        Queue<Throwable> errors = new ConcurrentLinkedQueue<>();
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        long releasedAt;
        try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
            for (int i = 0; i < THREADS; i++) {
                pool.execute(() -> {
                    ready.countDown();
                    try {
                        start.await();
                    } catch (InterruptedException ex) {
                        errors.add(ex);
                        return;
                    }
                    for (Integer request = requests.poll(); request != null; request = requests.poll()) {
                        long begin = System.nanoTime();
                        try {
                            bought[request] = purchase.buy(1000L + request);
                        } catch (Throwable ex) {
                            errors.add(ex);
                        }
                        long end = System.nanoTime();
                        latencies[request] = end - begin;
                        finishedAt[request] = end;
                    }
                });
            }
            ready.await();
            releasedAt = System.nanoTime();
            start.countDown();
            pool.shutdown();
            if (!pool.awaitTermination(5, TimeUnit.MINUTES)) {
                pool.shutdownNow();
                throw new AssertionError("Quá 5 phút chưa xong: vòng " + round + ", " + strategy);
            }
        }

        String where = "vòng " + round + ", " + strategy;
        if (!errors.isEmpty()) {
            throw new AssertionError(errors.size() + " lỗi ở " + where, errors.peek());
        }
        long[] succeeded = IntStream.range(0, CUSTOMERS).filter(i -> Boolean.TRUE.equals(bought[i]))
                .mapToLong(i -> latencies[i]).toArray();
        long[] soldOut = IntStream.range(0, CUSTOMERS).filter(i -> Boolean.FALSE.equals(bought[i]))
                .mapToLong(i -> latencies[i]).toArray();
        int rows = jdbc.queryForObject("SELECT count(*) FROM bench_reservations WHERE item_id = ?", Integer.class,
                benchId);
        int soldQuantity = jdbc.queryForObject("SELECT sold_quantity FROM bench_items WHERE id = ?", Integer.class,
                benchId);

        assertThat(succeeded.length + soldOut.length).as("thành công + hết suất, %s", where).isEqualTo(CUSTOMERS);
        assertThat(rows).as("số dòng bench_reservations = số thành công, %s", where).isEqualTo(succeeded.length);
        if (strategy != Strategy.KHONG_KHOA) {
            assertThat(succeeded.length).as("số lượt thành công, %s", where).isEqualTo(SLOTS);
        }
        if (strategy == Strategy.LUA) {
            assertThat(redis.opsForValue().get(FlashSaleKeys.stock(redisId))).as("fs:stock, %s", where).isEqualTo("0");
        }

        double elapsedMs = millis(Arrays.stream(finishedAt).map(each -> each - releasedAt).max().orElseThrow());
        return new Round(round, position, strategy, succeeded.length, soldOut.length, rows - SLOTS, soldQuantity,
                elapsedMs, CUSTOMERS / (elapsedMs / 1000), percentileMs(latencies, 50), percentileMs(latencies, 95),
                percentileMs(latencies, 100), percentileMs(succeeded, 95), percentileMs(soldOut, 95));
    }

    // ---------------------------------------------------------------- thống kê

    private static double millis(long nanos) {
        return nanos / 1_000_000.0;
    }

    /** Phân vị theo hạng gần nhất (nearest-rank), không nội suy; {@code null} khi không có giá trị nào. */
    private static Double percentileMs(long[] nanos, int percent) {
        if (nanos.length == 0) {
            return null;
        }
        long[] sorted = nanos.clone();
        Arrays.sort(sorted);
        return millis(sorted[Math.ceilDiv(percent * sorted.length, 100) - 1]);
    }

    /** Trung vị; số giá trị chẵn thì lấy trung bình hai giá trị giữa. */
    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
    }

    private static Double medianOrNull(List<Double> values) {
        double[] present = values.stream().filter(Objects::nonNull).mapToDouble(Double::doubleValue).toArray();
        return present.length == 0 ? null : median(present);
    }

    private static Summary summarize(Strategy strategy, List<Round> results) {
        List<Round> own = results.stream().filter(each -> each.strategy() == strategy).toList();
        return new Summary(strategy, spread(own, Round::oversold), spread(own, Round::requestsPerSecond),
                spread(own, Round::p95Ms), medianOrNull(own.stream().map(Round::p95SucceededMs).toList()),
                medianOrNull(own.stream().map(Round::p95SoldOutMs).toList()),
                own.stream().filter(each -> each.soldOut() > 0).count());
    }

    private static Spread spread(List<Round> rounds, ToDoubleFunction<Round> column) {
        double[] values = rounds.stream().mapToDouble(column).toArray();
        return new Spread(median(values), Arrays.stream(values).min().orElseThrow(),
                Arrays.stream(values).max().orElseThrow());
    }

    // ---------------------------------------------------------------- ghi kết quả

    private static String format(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    private static String optional(String pattern, Double value, String whenAbsent) {
        return value == null ? whenAbsent : format(pattern, value);
    }

    private static String csv(List<Round> results) {
        StringBuilder out = new StringBuilder("vong,thu_tu,cach,thanh_cong,het_suat,ban_vuot,sold_quantity,thoi_gian_ms,"
                + "yeu_cau_moi_giay,p50_ms,p95_ms,max_ms,p95_thanh_cong_ms,p95_het_suat_ms\n");
        for (Round each : results) {
            out.append(format("%d,%d,%s,%d,%d,%d,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%s,%s\n", each.round(), each.position(),
                    each.strategy(), each.succeeded(), each.soldOut(), each.oversold(), each.soldQuantity(),
                    each.elapsedMs(), each.requestsPerSecond(), each.p50Ms(), each.p95Ms(), each.maxMs(),
                    optional("%.3f", each.p95SucceededMs(), ""), optional("%.3f", each.p95SoldOutMs(), "")));
        }
        return out.toString();
    }

    private String markdown(Path root, ZonedDateTime startedAt, Duration total, List<Summary> summaries) {
        Info docker = DockerClientFactory.instance().client().infoCmd().exec();
        long hostMemory = ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean())
                .getTotalMemorySize();
        String redisVersion = redis.getRequiredConnectionFactory().getConnection().serverCommands().info("server")
                .getProperty("redis_version");
        String uncommitted = run(root, "git", "status", "--porcelain", "--", "flashsale-service", "database");

        StringBuilder out = new StringBuilder("# Kết quả đo ba cách trừ kho\n\n## Môi trường\n\n");
        out.append("- Bắt đầu: ").append(startedAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX")))
                .append(format("; chạy trong %d giây (gồm cả làm nóng)\n", total.toSeconds()));
        out.append("- Commit: `").append(run(root, "git", "rev-parse", "HEAD")).append("`\n");
        out.append("- Thay đổi chưa commit trong flashsale-service/ và database/: ")
                .append(uncommitted.isEmpty() ? "không có" : "`" + uncommitted.replaceAll("\\R", "`, `") + "`")
                .append('\n');
        out.append(format("- CPU: %s, %d luồng xử lý\n", cpuName(root), Runtime.getRuntime().availableProcessors()));
        out.append(format("- RAM: %.1f GiB\n", gibibytes(hostMemory)));
        out.append(format("- Docker: %d CPU, %.1f GiB RAM\n", docker.getNCPU(), gibibytes(docker.getMemTotal())));
        out.append("- Hệ điều hành: ").append(System.getProperty("os.name")).append('\n');
        out.append("- Java: ").append(System.getProperty("java.vm.name")).append(' ').append(Runtime.version())
                .append('\n');
        out.append("- PostgreSQL: ").append(setting("server_version")).append(" (container riêng; fsync=")
                .append(setting("fsync")).append(", synchronous_commit=").append(setting("synchronous_commit"))
                .append(", shared_buffers=").append(setting("shared_buffers")).append(")\n");
        out.append("- Redis: ").append(redisVersion).append(" (container riêng)\n");

        out.append(format("""

                ## Tham số và cách đo

                - Mỗi vòng: %d khách khác nhau, mỗi khách một yêu cầu mua 1 suất, tranh %d suất; %d luồng cùng xuất phát, lấy
                  yêu cầu từ một hàng đợi chung; món mới cho mỗi vòng.
                - Pool kết nối PostgreSQL: 30. Mức cô lập: READ COMMITTED.
                - Làm nóng %d vòng mỗi cách (bỏ kết quả), đo %d vòng mỗi cách.
                - Ba cách xen kẽ trong từng vòng, thứ tự lần lượt theo đủ 6 hoán vị: 123, 231, 312, 132, 321, 213 rồi lặp lại
                  (1 = KHONG_KHOA, 2 = KHOA_DONG, 3 = LUA); vòng thứ n dùng hoán vị thứ (n - 1) %% 6, đếm từ 0.
                - KHONG_KHOA: SELECT, UPDATE bằng giá trị đã đọc cộng 1, INSERT trong một giao dịch.
                - KHOA_DONG: như trên, SELECT ... FOR UPDATE.
                - LUA: script RESERVE của hệ thống trên Redis; giữ được suất thì UPDATE cộng 1 và INSERT trong một giao dịch.
                - Độ trễ: `System.nanoTime` quanh từng yêu cầu, gồm cả lúc chờ lấy kết nối. Phân vị theo hạng gần nhất.
                - Thời gian một vòng: từ lúc thả các luồng tới lúc yêu cầu cuối cùng xong; yeu_cau_moi_giay = %d / thời gian đó.
                - ban_vuot = số dòng bench_reservations - %d.

                ## Tổng hợp

                Trung vị, nhỏ nhất, lớn nhất tính trên %d vòng đo. Hai cột cuối là trung vị.

                """, CUSTOMERS, SLOTS, THREADS, WARM_UP_ROUNDS, ROUNDS, CUSTOMERS, SLOTS, ROUNDS));
        out.append("| cach | ban_vuot trung vị | nhỏ nhất | lớn nhất | yeu_cau_moi_giay trung vị | nhỏ nhất | lớn nhất "
                + "| p95_ms trung vị | nhỏ nhất | lớn nhất | p95_thanh_cong_ms | p95_het_suat_ms |\n");
        out.append("|---|").append("---:|".repeat(11)).append('\n');
        for (Summary each : summaries) {
            out.append(format("| %s | %.1f | %.0f | %.0f | %.1f | %.1f | %.1f | %.1f | %.1f | %.1f | %s | %s |\n",
                    each.strategy(), each.oversold().median(), each.oversold().min(), each.oversold().max(),
                    each.requestsPerSecond().median(), each.requestsPerSecond().min(), each.requestsPerSecond().max(),
                    each.p95Ms().median(), each.p95Ms().min(), each.p95Ms().max(),
                    optional("%.1f", each.p95SucceededMs(), "-"), optional("%.1f", each.p95SoldOutMs(), "-")));
        }
        out.append("\nSố vòng có yêu cầu hết suất (p95_het_suat_ms chỉ tính trên các vòng này): ");
        out.append(String.join(", ", summaries.stream()
                .map(each -> each.strategy() + " " + each.roundsWithSoldOut() + "/" + ROUNDS).toList())).append(".\n");
        out.append("\nSố đo từng vòng: [ket-qua-tung-vong.csv](ket-qua-tung-vong.csv).\n");
        return out.toString();
    }

    /** Không dấu để cửa sổ lệnh Windows nào cũng hiện đúng; rộng nhất 100 cột. */
    private static String consoleTable(List<Summary> summaries) {
        String line = "-".repeat(98) + "\n";
        StringBuilder out = new StringBuilder(format(
                "So sanh ba cach tru kho: %d khach, %d suat, %d luong, %d vong do moi cach\n", CUSTOMERS, SLOTS, THREADS,
                ROUNDS));
        out.append("t.vi = trung vi; p95 mua = p95_thanh_cong_ms; p95 het = p95_het_suat_ms\n").append(line);
        out.append(format("%-10s | %-16s | %-23s | %-20s | %7s | %7s\n", "cach", "ban_vuot", "yeu_cau_moi_giay", "p95_ms",
                "p95 mua", "p95 het"));
        out.append(format("%-10s | %6s %4s %4s | %7s %7s %7s | %6s %6s %6s | %7s | %7s\n", "", "t.vi", "min", "max",
                "t.vi", "min", "max", "t.vi", "min", "max", "t.vi", "t.vi")).append(line);
        for (Summary each : summaries) {
            out.append(format("%-10s | %6.1f %4.0f %4.0f | %7.1f %7.1f %7.1f | %6.1f %6.1f %6.1f | %7s | %7s\n",
                    each.strategy(), each.oversold().median(), each.oversold().min(), each.oversold().max(),
                    each.requestsPerSecond().median(), each.requestsPerSecond().min(), each.requestsPerSecond().max(),
                    each.p95Ms().median(), each.p95Ms().min(), each.p95Ms().max(),
                    optional("%.1f", each.p95SucceededMs(), "-"), optional("%.1f", each.p95SoldOutMs(), "-")));
        }
        return out.append(line).toString();
    }

    // ---------------------------------------------------------------- thông tin máy

    private String setting(String name) {
        return jdbc.queryForObject("SHOW " + name, String.class);
    }

    private static double gibibytes(long bytes) {
        return bytes / (1024.0 * 1024 * 1024);
    }

    private static Path repositoryRoot() {
        for (Path each = Path.of("").toAbsolutePath(); each != null; each = each.getParent()) {
            if (Files.exists(each.resolve(".git"))) {
                return each;
            }
        }
        throw new IllegalStateException("Không tìm thấy thư mục gốc của repo");
    }

    private static String cpuName(Path directory) {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            return System.getProperty("os.arch");
        }
        String output = run(directory, "reg", "query", "HKLM\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0", "/v",
                "ProcessorNameString");
        return output.substring(output.indexOf("REG_SZ") + "REG_SZ".length()).strip();
    }

    private static String run(Path directory, String... command) {
        try {
            Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (process.waitFor() != 0) {
                throw new IllegalStateException(String.join(" ", command) + ": " + output);
            }
            return output;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
