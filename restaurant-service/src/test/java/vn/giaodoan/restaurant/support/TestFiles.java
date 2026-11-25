package vn.giaodoan.restaurant.support;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Nội dung tệp mẫu cho test. Chỉ phần đầu tệp được service kiểm (PDF {@code %PDF-}, JPEG {@code FF D8 FF}, PNG 8 byte
 * chữ ký), nên tệp lớn chỉ cần đúng đầu rồi độn byte 0 tới kích thước mong muốn. Mọi kích thước là bội số của
 * {@link #MIB} ({@code 1024 * 1024} byte): "10 MB" của spec là 10 MiB = 10 485 760 byte.
 */
public final class TestFiles {

    /** 1 MiB = 1 048 576 byte. */
    public static final long MIB = 1024L * 1024L;

    public static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    public static final byte[] JPEG_HEADER = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
    public static final byte[] PNG_HEADER = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };

    private TestFiles() {
    }

    /** PDF nhỏ hợp lệ (đầu {@code %PDF-}). */
    public static byte[] pdf() {
        return "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    }

    /** PNG 1x1 hợp lệ. */
    public static byte[] png() {
        return Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");
    }

    /** JPEG nhỏ có đầu {@code FF D8 FF} và dấu kết {@code FF D9}. */
    public static byte[] jpeg() {
        return new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00,
                0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, (byte) 0xFF, (byte) 0xD9 };
    }

    /** Tệp chữ thuần, dùng đặt tên {@code gia.pdf} để thử kiểm theo nội dung (không phải PDF thật). */
    public static byte[] textPretendingToBePdf() {
        return "day khong phai pdf".getBytes(StandardCharsets.UTF_8);
    }

    /** Tệp rỗng. */
    public static byte[] empty() {
        return new byte[0];
    }

    /** Đúng {@code size} byte: bắt đầu bằng {@code header}, phần còn lại là byte 0. */
    public static byte[] padded(byte[] header, long size) {
        if (size < header.length || size > Integer.MAX_VALUE - 8) {
            throw new IllegalArgumentException("Kích thước không hợp lệ: " + size);
        }
        byte[] data = new byte[(int) size];
        System.arraycopy(header, 0, data, 0, header.length);
        return data;
    }

    /** Ảnh PNG đúng 5 MiB (5 242 880 byte): biên được phép của ảnh món (tính năng 005). */
    public static byte[] png5MiB() {
        return padded(PNG_HEADER, 5 * MIB);
    }

    /** Ảnh PNG 5 MiB + 1 byte: vượt giới hạn ảnh món. */
    public static byte[] png5MiBPlusOne() {
        return padded(PNG_HEADER, 5 * MIB + 1);
    }

    /** JPEG nhỏ hợp lệ khác {@link #jpeg()} một byte cuối, để thử "ảnh khác" khi thay ảnh. */
    public static byte[] jpegSmall() {
        byte[] data = jpeg().clone();
        data[data.length - 2] = (byte) 0xFE;
        return data;
    }

    public static byte[] largePdf(long size) {
        return padded(PDF_HEADER, size);
    }

    public static byte[] largeJpeg(long size) {
        return padded(JPEG_HEADER, size);
    }

    public static byte[] largePng(long size) {
        return padded(PNG_HEADER, size);
    }

    /** Như {@link #padded} nhưng theo luồng, không nạp cả tệp vào bộ nhớ (dùng cho thân lớn hơn 21 MiB). */
    public static InputStream paddedStream(byte[] header, long size) {
        if (size < header.length) {
            throw new IllegalArgumentException("Kích thước không hợp lệ: " + size);
        }
        return new InputStream() {
            private long position;

            @Override
            public int read() {
                if (position >= size) {
                    return -1;
                }
                int value = position < header.length ? header[(int) position] & 0xFF : 0;
                position++;
                return value;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) {
                if (position >= size) {
                    return -1;
                }
                int count = (int) Math.min(length, size - position);
                for (int i = 0; i < count; i++) {
                    buffer[offset + i] = position < header.length ? header[(int) position] : 0;
                    position++;
                }
                return count;
            }
        };
    }
}
