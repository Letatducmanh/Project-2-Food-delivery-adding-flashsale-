package vn.giaodoan.flashsale.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Chuyển tiếp TCP bằng JDK đặt giữa test và Redis thật (tính năng 014; research.md D212): cắt hẳn được đường nối, hoặc nuốt
 * đúng một phản hồi của lệnh Redis ĐÃ CHẠY rồi đóng kết nối, sau đó vẫn nhận kết nối mới.
 */
public final class TcpRelay implements AutoCloseable {

    private final String host;
    private final int port;
    private final ServerSocket server;
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();
    private final AtomicReference<String> swallowReplyOf = new AtomicReference<>();
    private final AtomicBoolean swallowed = new AtomicBoolean();
    private volatile boolean blocked;

    public TcpRelay(String host, int port) throws IOException {
        this.host = host;
        this.port = port;
        this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofPlatform().daemon().start(this::accept);
    }

    public int port() {
        return server.getLocalPort();
    }

    /** Lần tới client gửi dữ liệu chứa {@code marker}: vẫn chuyển tới Redis, bỏ phản hồi và đóng kết nối đó. */
    public void swallowNextReplyTo(String marker) {
        swallowed.set(false);
        swallowReplyOf.set(marker);
    }

    public boolean swallowed() {
        return swallowed.get();
    }

    /** Đóng mọi kết nối đang có và từ chối kết nối mới cho tới {@link #unblock()} (tính năng 015). */
    public void block() {
        synchronized (sockets) {
            blocked = true;
            sockets.forEach(TcpRelay::closeQuietly);
            sockets.clear();
        }
    }

    public void unblock() {
        blocked = false;
    }

    /** Đóng mọi kết nối và không nhận kết nối mới. */
    public void cut() {
        close();
    }

    @Override
    public void close() {
        closeQuietly(server);
        sockets.forEach(TcpRelay::closeQuietly);
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket client = server.accept();
                Socket upstream = new Socket(host, port);
                synchronized (sockets) {
                    if (blocked) {
                        closeQuietly(client);
                        closeQuietly(upstream);
                        continue;
                    }
                    sockets.add(client);
                    sockets.add(upstream);
                }
                AtomicBoolean dropReply = new AtomicBoolean();
                Thread.ofPlatform().daemon().start(() -> pump(client, upstream, dropReply, true));
                Thread.ofPlatform().daemon().start(() -> pump(upstream, client, dropReply, false));
            } catch (IOException ex) {
                return;
            }
        }
    }

    private void pump(Socket from, Socket to, AtomicBoolean dropReply, boolean fromClient) {
        try (InputStream in = from.getInputStream(); OutputStream out = to.getOutputStream()) {
            byte[] buffer = new byte[65536];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                if (fromClient) {
                    String marker = swallowReplyOf.get();
                    if (marker != null && new String(buffer, 0, read, StandardCharsets.ISO_8859_1).contains(marker)
                            && swallowReplyOf.compareAndSet(marker, null)) {
                        dropReply.set(true);
                    }
                } else if (dropReply.get()) {
                    // Redis đã trả lời nghĩa là lệnh đã chạy: nuốt phản hồi và cắt kết nối
                    swallowed.set(true);
                    break;
                }
                out.write(buffer, 0, read);
                out.flush();
            }
        } catch (IOException ex) {
            // một đầu đã đóng
        } finally {
            closeQuietly(from);
            closeQuietly(to);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception ex) {
            // đã đóng
        }
    }
}
