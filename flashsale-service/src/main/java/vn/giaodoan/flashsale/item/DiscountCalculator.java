package vn.giaodoan.flashsale.item;

/** Mức giảm giá (contracts/common.md mục 6): phần nguyên, cắt xuống, của {@code (giá gốc - giá sale) × 100 / giá gốc}. */
public final class DiscountCalculator {

    private DiscountCalculator() {
    }

    public static int percent(long originalPrice, long salePrice) {
        if (originalPrice <= 0) {
            return 0;
        }
        return (int) Math.floorDiv((originalPrice - salePrice) * 100, originalPrice);
    }
}
