package vn.giaodoan.restaurant.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Ảnh món chỉ nhận JPEG và PNG theo NỘI DUNG THẬT (FR-035, research.md D25): dùng {@link FileTypeDetector} của 004
 * (không sửa) rồi lọc bằng {@link DishImageStorage#isAllowedImage(DetectedType)}. PDF bị từ chối; khai báo mâu thuẫn nội
 * dung bị từ chối.
 */
class DishImageTypeTest {

    private final FileTypeDetector detector = new FileTypeDetector();

    private boolean accepted(byte[] data, String declared) throws IOException {
        Optional<DetectedType> type = detector.detect(new ByteArrayInputStream(data), declared);
        return type.filter(DishImageStorage::isAllowedImage).isPresent();
    }

    @Test
    void jpegAndPngAreAccepted() throws IOException {
        assertThat(accepted(TestFiles.jpeg(), "image/jpeg")).isTrue();
        assertThat(accepted(TestFiles.png(), "image/png")).isTrue();
        assertThat(accepted(TestFiles.jpeg(), null)).isTrue();
        assertThat(accepted(TestFiles.png(), "application/octet-stream")).isTrue();
    }

    @Test
    void aPdfIsRejectedEvenThoughFeature004RecognisesIt() throws IOException {
        assertThat(detector.detect(new ByteArrayInputStream(TestFiles.pdf()))).contains(DetectedType.PDF);
        assertThat(accepted(TestFiles.pdf(), "application/pdf")).isFalse();
        assertThat(accepted(TestFiles.pdf(), "image/png")).isFalse();
        assertThat(DishImageStorage.isAllowedImage(DetectedType.PDF)).isFalse();
    }

    @Test
    void textRenamedToPngIsRejectedByContent() throws IOException {
        assertThat(accepted(TestFiles.textPretendingToBePdf(), "image/png")).isFalse();
        assertThat(accepted("MZ-chuong-trinh-thuc-thi".getBytes(), "image/jpeg")).isFalse();
    }

    @Test
    void anEmptyFileIsRejected() throws IOException {
        assertThat(accepted(TestFiles.empty(), "image/png")).isFalse();
    }

    @Test
    void aDeclarationThatContradictsTheRealContentIsRejected() throws IOException {
        assertThat(accepted(TestFiles.png(), "image/jpeg")).isFalse();
        assertThat(accepted(TestFiles.jpeg(), "image/png")).isFalse();
        assertThat(accepted(TestFiles.png(), "application/pdf")).isFalse();
    }

    @Test
    void onlyJpegAndPngAreAllowedTypes() {
        assertThat(DishImageStorage.isAllowedImage(DetectedType.JPEG)).isTrue();
        assertThat(DishImageStorage.isAllowedImage(DetectedType.PNG)).isTrue();
        assertThat(DishImageStorage.isAllowedImage(new DetectedType("image/gif", "gif"))).isFalse();
    }
}
