package vn.giaodoan.restaurant.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Máy khách HTTP/1.1 thô bằng {@link Socket}, chỉ dùng cho ca gửi thân lớn hơn giới hạn của service. Khi thân vượt
 * {@code spring.servlet.multipart.max-request-size}, Tomcat trả 413 rồi đóng kết nối trong lúc máy khách còn đang gửi
 * (thân còn lại lớn hơn {@code server.tomcat.max-swallow-size}); {@link java.net.http.HttpClient} của JDK khi đó có thể báo
 * lỗi ngắt kết nối thay vì đưa phản hồi 413 ra. Lớp này vừa gửi vừa đọc phản hồi ở luồng riêng, và coi lỗi ghi khi bị
 * đóng kết nối là bình thường, để lấy được phản hồi nếu máy chủ đã kịp gửi.
 */
public final class RawHttp {

    private RawHttp() {
    }

    /**
     * Kết quả: {@code status} là mã HTTP đọc được ({@code -1} nếu không nhận được dòng trạng thái nào),
     * {@code body} là thân phản hồi đã giải mã chunked (có thể rỗng nếu phản hồi bị cắt), {@code writeFailure} nêu
     * ngoại lệ khi gửi (hoặc {@code null}), {@code readFailure} nêu ngoại lệ khi đọc (hoặc {@code null}).
     */
    public record Result(int status, String body, String writeFailure, String readFailure, boolean writeCompleted) {
    }

    public static Result post(int port, String path, String[] headers, String contentType, Long contentLength,
            InputStream body) throws IOException, InterruptedException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(60_000);
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();

            StringBuilder head = new StringBuilder("POST ").append(path).append(" HTTP/1.1\r\n")
                    .append("Host: localhost:").append(port).append("\r\n")
                    .append("Content-Type: ").append(contentType).append("\r\n")
                    .append("Connection: close\r\n");
            for (String header : headers) {
                head.append(header).append("\r\n");
            }
            if (contentLength != null) {
                head.append("Content-Length: ").append(contentLength).append("\r\n");
            } else {
                head.append("Transfer-Encoding: chunked\r\n");
            }
            head.append("\r\n");

            ByteArrayOutputStream received = new ByteArrayOutputStream();
            String[] readFailure = new String[1];
            Thread reader = new Thread(() -> {
                byte[] buffer = new byte[8192];
                try {
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        synchronized (received) {
                            received.write(buffer, 0, count);
                        }
                    }
                } catch (IOException e) {
                    readFailure[0] = e.getClass().getSimpleName();
                }
            }, "raw-http-reader");
            reader.start();

            String writeFailure = null;
            boolean writeCompleted = false;
            try {
                out.write(head.toString().getBytes(StandardCharsets.US_ASCII));
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = body.read(buffer)) != -1) {
                    if (contentLength == null) {
                        out.write((Integer.toHexString(count) + "\r\n").getBytes(StandardCharsets.US_ASCII));
                        out.write(buffer, 0, count);
                        out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                    } else {
                        out.write(buffer, 0, count);
                    }
                }
                if (contentLength == null) {
                    out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                }
                out.flush();
                writeCompleted = true;
            } catch (IOException e) {
                writeFailure = e.getClass().getSimpleName();
            }
            reader.join(60_000);

            byte[] bytes;
            synchronized (received) {
                bytes = received.toByteArray();
            }
            return parse(bytes, writeFailure, readFailure[0], writeCompleted);
        }
    }

    private static Result parse(byte[] bytes, String writeFailure, String readFailure, boolean writeCompleted) {
        // một byte một ký tự để độ dài chunk (tính bằng byte) khớp chỉ số chuỗi; thân được giải mã UTF-8 ở cuối
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        int lineEnd = text.indexOf("\r\n");
        if (!text.startsWith("HTTP/1.1 ") || lineEnd < 0) {
            return new Result(-1, "", writeFailure, readFailure, writeCompleted);
        }
        int status = Integer.parseInt(text.substring(9, 12));
        int headerEnd = text.indexOf("\r\n\r\n");
        String body = "";
        if (headerEnd >= 0) {
            String headers = text.substring(0, headerEnd).toLowerCase();
            String rest = text.substring(headerEnd + 4);
            body = headers.contains("transfer-encoding: chunked") ? dechunk(rest) : rest;
        }
        return new Result(status, new String(body.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8),
                writeFailure, readFailure, writeCompleted);
    }

    private static String dechunk(String chunked) {
        StringBuilder out = new StringBuilder();
        int index = 0;
        while (index < chunked.length()) {
            int lineEnd = chunked.indexOf("\r\n", index);
            if (lineEnd < 0) {
                break;
            }
            int size;
            try {
                size = Integer.parseInt(chunked.substring(index, lineEnd).trim(), 16);
            } catch (NumberFormatException e) {
                break;
            }
            if (size == 0) {
                break;
            }
            int start = lineEnd + 2;
            int end = Math.min(start + size, chunked.length());
            out.append(chunked, start, end);
            index = end + 2;
        }
        return out.toString();
    }
}
