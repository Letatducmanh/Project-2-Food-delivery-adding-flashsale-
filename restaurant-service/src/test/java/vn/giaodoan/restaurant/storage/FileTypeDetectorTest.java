package vn.giaodoan.restaurant.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import vn.giaodoan.restaurant.support.TestFiles;

/** Nhận diện loại tệp bằng dấu hiệu đầu tệp (research.md D1), không tin tên tệp hay khai báo của người gửi. */
class FileTypeDetectorTest {

    private final FileTypeDetector detector = new FileTypeDetector();

    @Test
    void pdfIsRecognisedByPercentPdfAtOffsetZero() {
        Optional<DetectedType> type = detector.detect(TestFiles.pdf());

        assertThat(type).isPresent();
        assertThat(type.get().contentType()).isEqualTo("application/pdf");
        assertThat(type.get().extension()).isEqualTo("pdf");
    }

    @Test
    void jpegIsRecognisedByFfD8Ff() {
        Optional<DetectedType> type = detector.detect(TestFiles.jpeg());

        assertThat(type).isPresent();
        assertThat(type.get().contentType()).isEqualTo("image/jpeg");
        assertThat(type.get().extension()).isEqualTo("jpg");
    }

    @Test
    void pngIsRecognisedByEightByteSignature() {
        Optional<DetectedType> type = detector.detect(TestFiles.png());

        assertThat(type).isPresent();
        assertThat(type.get().contentType()).isEqualTo("image/png");
        assertThat(type.get().extension()).isEqualTo("png");
    }

    @Test
    void plainTextIsNotRecognised() {
        assertThat(detector.detect(TestFiles.textPretendingToBePdf())).isEmpty();
    }

    @Test
    void emptyFileIsNotRecognised() {
        assertThat(detector.detect(TestFiles.empty())).isEmpty();
    }

    @Test
    void fileShorterThanTheSignatureIsNotRecognised() {
        // 3 byte đầu của chữ ký PNG
        assertThat(detector.detect(new byte[] { (byte) 0x89, 0x50, 0x4E })).isEmpty();
        // 4 byte đầu của "%PDF-"
        assertThat(detector.detect("%PDF".getBytes())).isEmpty();
        // 2 byte đầu của chữ ký JPEG
        assertThat(detector.detect(new byte[] { (byte) 0xFF, (byte) 0xD8 })).isEmpty();
    }

    @Test
    void garbageBeforePercentPdfIsRejectedStrictly() {
        byte[] data = ("\n\n%PDF-1.4\n%%EOF").getBytes();

        assertThat(detector.detect(data)).isEmpty();
    }

    @Test
    void signatureThatIsOnlyAPrefixOfAnotherIsNotEnough() {
        // đúng 7 byte đầu của PNG nhưng byte thứ 8 sai
        byte[] almostPng = { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0B };

        assertThat(detector.detect(almostPng)).isEmpty();
    }

    @Test
    void extensionComesOnlyFromTheDetectedContentTypeTable() {
        assertThat(DetectedType.forContentType("application/pdf")).map(DetectedType::extension).contains("pdf");
        assertThat(DetectedType.forContentType("image/jpeg")).map(DetectedType::extension).contains("jpg");
        assertThat(DetectedType.forContentType("image/png")).map(DetectedType::extension).contains("png");
        assertThat(DetectedType.forContentType("image/gif")).isEmpty();
        assertThat(DetectedType.forContentType("application/x-msdownload")).isEmpty();
        assertThat(DetectedType.forContentType(null)).isEmpty();
    }

    @Test
    void declaredContentTypeThatContradictsTheContentIsRejected() {
        // PNG thật nhưng khai là PDF
        assertThat(detector.detect(TestFiles.png(), "application/pdf")).isEmpty();
        // PDF thật nhưng khai là ảnh
        assertThat(detector.detect(TestFiles.pdf(), "image/png")).isEmpty();
        assertThat(detector.detect(TestFiles.pdf(), "image/jpeg")).isEmpty();
        // JPEG thật nhưng khai là PNG
        assertThat(detector.detect(TestFiles.jpeg(), "image/png")).isEmpty();
    }

    @Test
    void declaredContentTypeThatMatchesIsAccepted() {
        assertThat(detector.detect(TestFiles.pdf(), "application/pdf")).isPresent();
        assertThat(detector.detect(TestFiles.png(), "image/png")).isPresent();
        assertThat(detector.detect(TestFiles.jpeg(), "image/jpeg")).isPresent();
        // không phân biệt hoa thường, bỏ phần tham số
        assertThat(detector.detect(TestFiles.pdf(), "Application/PDF; charset=binary")).isPresent();
    }

    @Test
    void octetStreamDeclarationIsTreatedAsNoDeclaration() {
        assertThat(detector.detect(TestFiles.pdf(), "application/octet-stream")).map(DetectedType::contentType)
                .contains("application/pdf");
        assertThat(detector.detect(TestFiles.png(), "application/octet-stream")).map(DetectedType::extension)
                .contains("png");
        assertThat(detector.detect(TestFiles.jpeg(), "application/octet-stream")).map(DetectedType::extension)
                .contains("jpg");
        // không phân biệt hoa thường, bỏ phần tham số
        assertThat(detector.detect(TestFiles.pdf(), "Application/Octet-Stream; charset=binary")).isPresent();
    }

    @Test
    void octetStreamNeverMakesUnrecognisedContentValid() {
        assertThat(detector.detect(TestFiles.textPretendingToBePdf(), "application/octet-stream")).isEmpty();
        assertThat(detector.detect(TestFiles.empty(), "application/octet-stream")).isEmpty();
    }

    @Test
    void anyOtherDeclarationThatDiffersFromTheRealTypeIsStillRejected() {
        // nội dung PDF thật
        assertThat(detector.detect(TestFiles.pdf(), "image/jpg")).isEmpty();
        assertThat(detector.detect(TestFiles.pdf(), "image/png")).isEmpty();
        assertThat(detector.detect(TestFiles.pdf(), "image/jpeg")).isEmpty();
        assertThat(detector.detect(TestFiles.pdf(), "text/plain")).isEmpty();
        assertThat(detector.detect(TestFiles.pdf(), "application/x-msdownload")).isEmpty();
        // "image/jpg" không phải loại chuẩn: cũng không được coi là image/jpeg
        assertThat(detector.detect(TestFiles.jpeg(), "image/jpg")).isEmpty();
        // gần giống octet-stream nhưng không phải
        assertThat(detector.detect(TestFiles.png(), "application/octet-stream2")).isEmpty();
    }

    @Test
    void octetStreamDeclarationIsAlsoIgnoredByTheStreamVersion() throws IOException {
        assertThat(detector.detect(new ByteArrayInputStream(TestFiles.pdf()), "application/octet-stream")).isPresent();
        assertThat(detector.detect(new ByteArrayInputStream(TestFiles.pdf()), "image/jpg")).isEmpty();
    }

    @Test
    void missingDeclaredContentTypeIsIgnored() {
        assertThat(detector.detect(TestFiles.png(), null)).isPresent();
        assertThat(detector.detect(TestFiles.png(), "")).isPresent();
        assertThat(detector.detect(TestFiles.png(), "  ")).isPresent();
    }

    @Test
    void declaredContentTypeNeverMakesUnrecognisedContentValid() {
        assertThat(detector.detect(TestFiles.textPretendingToBePdf(), "application/pdf")).isEmpty();
    }

    @Test
    void fileNameIsNotAnInputSoAnExeNamedPngContentIsStillPng() {
        // Bộ nhận diện không nhận tên tệp: nội dung PNG (tên gốc "anh.exe" nằm ở tầng gọi) vẫn là PNG, đuôi png
        Optional<DetectedType> type = detector.detect(TestFiles.png(), "image/png");

        assertThat(type).isPresent();
        assertThat(type.get().extension()).isEqualTo("png");
    }

    @Test
    void streamVersionReadsOnlyTheFirstEightBytes() throws IOException {
        CountingStream stream = new CountingStream(TestFiles.largePdf(1_000_000));

        Optional<DetectedType> type = detector.detect(stream);

        assertThat(type).isPresent();
        assertThat(stream.bytesRead).isLessThanOrEqualTo(FileTypeDetector.HEAD_BYTES).isEqualTo(8);
    }

    @Test
    void streamVersionHandlesEmptyAndShortStreams() throws IOException {
        assertThat(detector.detect(new ByteArrayInputStream(new byte[0]))).isEmpty();
        assertThat(detector.detect(new ByteArrayInputStream(new byte[] { (byte) 0x89, 0x50, 0x4E }))).isEmpty();
    }

    @Test
    void streamVersionChecksTheDeclaredType() throws IOException {
        assertThat(detector.detect(new ByteArrayInputStream(TestFiles.png()), "image/png")).isPresent();
        assertThat(detector.detect(new ByteArrayInputStream(TestFiles.png()), "application/pdf")).isEmpty();
    }

    /** Đếm số byte đã đọc để chứng minh chỉ đọc phần đầu. */
    private static final class CountingStream extends InputStream {

        private final InputStream delegate;
        int bytesRead;

        CountingStream(byte[] data) {
            this.delegate = new ByteArrayInputStream(data);
        }

        @Override
        public int read() throws IOException {
            int value = delegate.read();
            if (value >= 0) {
                bytesRead++;
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = delegate.read(buffer, offset, length);
            if (count > 0) {
                bytesRead += count;
            }
            return count;
        }
    }
}
