package vn.giaodoan.restaurant.storage;

import org.springframework.stereotype.Component;
import vn.giaodoan.restaurant.config.DocumentProperties;

/**
 * Kho tệp giấy tờ trên đĩa (research.md D1, D2 của 004). Từ tính năng 005 cách ghi, đọc, xóa nằm ở lớp cơ sở
 * {@link FileStore} (dùng chung với kho ảnh món); lớp này chỉ gắn thư mục và giới hạn dung lượng của giấy tờ
 * ({@code app.documents.*}). Chữ ký công khai và hành vi không đổi: {@link FileTooLargeException} và
 * {@link FileMissingException} vẫn truy cập được qua tên {@code DocumentStorage.FileTooLargeException},
 * {@code DocumentStorage.FileMissingException} (thành viên kế thừa).
 */
@Component
public class DocumentStorage extends FileStore {

    public DocumentStorage(DocumentProperties properties) {
        super(properties.dir(), properties.maxFileBytes(), "giấy tờ");
    }
}
