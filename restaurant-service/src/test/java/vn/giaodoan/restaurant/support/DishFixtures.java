package vn.giaodoan.restaurant.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishRepository;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.menu.MenuCategoryRepository;

/**
 * Tạo trực tiếp bằng repository danh mục và món ở TRẠNG THÁI BẤT KỲ ({@code PENDING}, {@code APPROVED}, {@code REJECTED},
 * {@code REMOVED}, có hoặc không đã xóa mềm), mỗi món có tệp ảnh thật trong kho ảnh, để test từng user story của tính
 * năng 005 độc lập, không phải đi qua đủ luồng thêm, duyệt, từ chối, gỡ (mẫu {@link RestaurantFixtures}).
 *
 * <p>Mặc định: món "Món thử", giá 55 000, còn món, {@code PENDING}, không danh mục, ảnh PNG, {@code submittedAt = now},
 * {@code resubmitted = false}. Món {@code APPROVED}, {@code REJECTED}, {@code REMOVED} có {@code reviewedBy = 1} và
 * {@code reviewedAt = submittedAt + 60 giây}; {@code REJECTED} và {@code REMOVED} có lý do (bắt buộc bởi
 * {@code ck_dishes_reason}).
 */
public final class DishFixtures {

    private final DishRepository dishes;
    private final MenuCategoryRepository categories;
    private final Path imagesDir;

    public DishFixtures(DishRepository dishes, MenuCategoryRepository categories, Path imagesDir) {
        this.dishes = dishes;
        this.categories = categories;
        this.imagesDir = imagesDir;
    }

    /** Danh mục của quán {@code restaurantId} với thứ tự hiển thị cho trước. */
    public MenuCategory category(long restaurantId, String name, int displayOrder) {
        return categories.saveAndFlush(MenuCategory.create(restaurantId, name, (short) displayOrder, Instant.now()));
    }

    /** Bắt đầu dựng món của quán {@code restaurantId}. */
    public Builder dish(long restaurantId) {
        return new Builder(restaurantId);
    }

    public final class Builder {

        private final long restaurantId;
        private String name = "Món thử";
        private String description = "Mô tả món thử";
        private long price = 55_000;
        private Long categoryId;
        private DishStatus status = DishStatus.PENDING;
        private String reviewNote;
        private boolean available = true;
        private Instant submittedAt = Instant.now();
        private boolean resubmitted;
        private Instant deletedAt;
        private boolean writeImageFile = true;
        private boolean jpeg;

        private Builder(long restaurantId) {
            this.restaurantId = restaurantId;
        }

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder price(long price) {
            this.price = price;
            return this;
        }

        public Builder category(MenuCategory category) {
            this.categoryId = category.getId();
            return this;
        }

        public Builder status(DishStatus status) {
            this.status = status;
            return this;
        }

        /** Lý do từ chối hoặc gỡ (chỉ có nghĩa khi {@code REJECTED} hoặc {@code REMOVED}). */
        public Builder reviewNote(String reviewNote) {
            this.reviewNote = reviewNote;
            return this;
        }

        public Builder available(boolean available) {
            this.available = available;
            return this;
        }

        /** Thời điểm gửi duyệt (để thử thứ tự hàng chờ); cũng là {@code createdAt} và {@code updatedAt}. */
        public Builder submittedAt(Instant submittedAt) {
            this.submittedAt = submittedAt;
            return this;
        }

        public Builder resubmitted(boolean resubmitted) {
            this.resubmitted = resubmitted;
            return this;
        }

        /** Món đã xóa mềm. */
        public Builder deleted(Instant deletedAt) {
            this.deletedAt = deletedAt;
            return this;
        }

        /** Có bản ghi nhưng KHÔNG ghi tệp ảnh vào kho (để thử {@code IMAGE_FILE_MISSING}). */
        public Builder withoutImageFile() {
            this.writeImageFile = false;
            return this;
        }

        /** Ảnh là JPEG thay vì PNG. */
        public Builder jpeg() {
            this.jpeg = true;
            return this;
        }

        public Dish create() {
            String key = UUID.randomUUID() + (jpeg ? ".jpg" : ".png");
            if (writeImageFile) {
                try {
                    Files.createDirectories(imagesDir);
                    Files.write(imagesDir.resolve(key), jpeg ? TestFiles.jpeg() : TestFiles.png());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            Dish dish = Dish.submitNew(restaurantId, categoryId, name, description, key, price, submittedAt);
            dish.setApprovalStatus(status);
            if (status != DishStatus.PENDING) {
                dish.setReviewedBy(1L);
                dish.setReviewedAt(submittedAt.plusSeconds(60));
            }
            if (status == DishStatus.REJECTED || status == DishStatus.REMOVED) {
                dish.setReviewNote(reviewNote != null ? reviewNote
                        : status == DishStatus.REJECTED ? "Ảnh món không rõ" : "Món vi phạm quy định");
            }
            dish.setAvailable(available);
            dish.setResubmitted(resubmitted);
            dish.setDeletedAt(deletedAt);
            return dishes.saveAndFlush(dish);
        }
    }
}
