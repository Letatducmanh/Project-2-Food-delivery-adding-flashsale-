package vn.giaodoan.restaurant.support;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Dựng yêu cầu {@code multipart/form-data} đúng contracts/restaurant-api.md mục 2 (nộp hồ sơ) và mục 6 (nộp giấy tờ)
 * thành {@link BodyPublisher} cho {@link java.net.http.HttpClient} của JDK. Có hai kiểu gửi: biết trước kích thước
 * ({@link Multipart#publisher()}, có {@code Content-Length}) và tải theo luồng không biết kích thước
 * ({@link Multipart#chunkedPublisher()}, thân chunked). Tệp độn ({@link Multipart#filePadded}) được sinh theo luồng nên
 * gửi được thân lớn hơn 21 MiB mà không nạp cả thân vào bộ nhớ.
 */
public final class RestaurantRequests {

    public static final String SUBMIT_PATH = "/restaurants/me";

    private RestaurantRequests() {
    }

    public static String documentPath(String docType) {
        return "/restaurants/me/documents/" + docType;
    }

    /** Biểu mẫu nộp hồ sơ hợp lệ: đủ trường chữ, hai loại hình (2 là chính, 1 là phụ) và hai tệp hợp lệ. */
    public static Multipart validSubmit() {
        return new Multipart()
                .field("name", "Quán Bún Bò Cô Ba")
                .field("phone", "0901 234 567")
                .field("street", "12 Nguyễn Trãi")
                .field("ward", "Phường Bến Thành")
                .field("province", "TP. Hồ Chí Minh")
                .field("cuisineIds", "2")
                .field("cuisineIds", "1")
                .file("businessLicense", "gpkd.pdf", "application/pdf", TestFiles.pdf())
                .file("foodSafetyCertificate", "attp.png", "image/png", TestFiles.png());
    }

    public static final String DISHES_PATH = "/restaurants/me/dishes";
    public static final String CATEGORIES_PATH = "/restaurants/me/menu-categories";

    public static String dishPath(long dishId) {
        return DISHES_PATH + "/" + dishId;
    }

    public static String categoryPath(long categoryId) {
        return CATEGORIES_PATH + "/" + categoryId;
    }

    /** Biểu mẫu thêm món hợp lệ (tính năng 005): tên, mô tả, giá 55 000 và ảnh PNG; chưa có {@code categoryId}. */
    public static Multipart validDish() {
        return new Multipart()
                .field("name", "Bún bò Huế")
                .field("description", "Nước dùng đậm, chả cua, giò heo")
                .field("price", "55000")
                .file("image", "bunbo.png", "image/png", TestFiles.png());
    }

    /** Biểu mẫu sửa món hợp lệ (tính năng 005): {@code version}, tên, mô tả; không ảnh mới (giữ ảnh cũ). */
    public static Multipart validDishEdit(long version) {
        return new Multipart()
                .field("version", Long.toString(version))
                .field("name", "Bún bò Huế đặc biệt")
                .field("description", "Thêm giò heo");
    }

    /** Biểu mẫu nộp giấy tờ: một phần tệp {@code file}. */
    public static Multipart upload(String filename, String contentType, byte[] data) {
        return new Multipart().file("file", filename, contentType, data);
    }

    /** Một biểu mẫu {@code multipart/form-data} đang dựng. */
    public static final class Multipart {

        private record Part(String name, String filename, String contentType, byte[] data, byte[] header,
                long paddedSize) {

            boolean isFile() {
                return filename != null;
            }

            long dataLength() {
                return data != null ? data.length : paddedSize;
            }
        }

        private final String boundary = "----restaurant-test-" + UUID.randomUUID();
        private final List<Part> parts = new ArrayList<>();

        /** Thêm một trường chữ; gọi lại cùng tên để lặp trường (ví dụ {@code cuisineIds}). */
        public Multipart field(String name, String value) {
            parts.add(new Part(name, null, null, value.getBytes(StandardCharsets.UTF_8), null, 0));
            return this;
        }

        /** Thêm một tệp có nội dung trong bộ nhớ. */
        public Multipart file(String name, String filename, String contentType, byte[] data) {
            parts.add(new Part(name, filename, contentType, data, null, 0));
            return this;
        }

        /** Thêm một tệp đúng {@code size} byte (đầu {@code header}, phần còn lại byte 0), sinh theo luồng. */
        public Multipart filePadded(String name, String filename, String contentType, byte[] header, long size) {
            parts.add(new Part(name, filename, contentType, null, header, size));
            return this;
        }

        /** Bỏ mọi phần có tên đã cho (để thử thiếu trường hoặc thiếu tệp). */
        public Multipart without(String name) {
            parts.removeIf(part -> part.name().equals(name));
            return this;
        }

        /** Thay mọi phần chữ cùng tên bằng đúng một giá trị mới (đặt cuối danh sách). */
        public Multipart replaceField(String name, String value) {
            return without(name).field(name, value);
        }

        public String contentType() {
            return "multipart/form-data; boundary=" + boundary;
        }

        /** Tổng số byte của thân: dùng cho {@code Content-Length}. */
        public long contentLength() {
            long total = closing().length;
            for (Part part : parts) {
                total += partHeader(part).length + part.dataLength() + 2;
            }
            return total;
        }

        /** Thân có {@code Content-Length}. */
        public BodyPublisher publisher() {
            return HttpRequest.BodyPublishers.fromPublisher(chunkedPublisher(), contentLength());
        }

        /** Thân tải theo luồng, không có {@code Content-Length} (HTTP/1.1 gửi chunked). */
        public BodyPublisher chunkedPublisher() {
            return HttpRequest.BodyPublishers.ofInputStream(this::openStream);
        }

        /** Luồng byte của cả thân (mỗi lần gọi mở một luồng mới). */
        public InputStream openStream() {
            List<InputStream> streams = new ArrayList<>();
            for (Part part : parts) {
                streams.add(new ByteArrayInputStream(partHeader(part)));
                streams.add(part.data() != null
                        ? new ByteArrayInputStream(part.data())
                        : TestFiles.paddedStream(part.header(), part.paddedSize()));
                streams.add(new ByteArrayInputStream(new byte[] { '\r', '\n' }));
            }
            streams.add(new ByteArrayInputStream(closing()));
            return new SequenceInputStream(Collections.enumeration(streams));
        }

        private byte[] partHeader(Part part) {
            StringBuilder header = new StringBuilder("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"").append(part.name()).append('"');
            if (part.isFile()) {
                header.append("; filename=\"").append(part.filename()).append('"');
            }
            header.append("\r\n");
            if (part.isFile()) {
                header.append("Content-Type: ").append(part.contentType()).append("\r\n");
            }
            header.append("\r\n");
            return header.toString().getBytes(StandardCharsets.UTF_8);
        }

        private byte[] closing() {
            return ("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        }
    }
}
