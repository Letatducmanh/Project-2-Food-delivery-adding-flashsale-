package vn.giaodoan.restaurant.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

/**
 * Kiểm phản hồi của đường đọc công khai (tính năng 006) không lộ trường nội bộ
 * (specs/006-khach-xem-quan/contracts/public-api.md mục 6). Duyệt đệ quy toàn bộ JSON, kiểm theo tên trường ở mọi độ
 * sâu. Hai ngoại lệ về {@code description}: của <b>món</b> trong thực đơn ({@code categories[].dishes[]}) và của
 * <b>quán</b> ở gốc phản hồi chi tiết quán ({@code $}, tính năng 007). Khóa tệp ảnh quán ({@code logoKey},
 * {@code coverKey}, {@code logo_url}, {@code cover_image_url}) không bao giờ được xuất hiện.
 */
public final class PublicResponseAssertions {

    /** Tên trường không bao giờ được xuất hiện (mục 6; gồm các tên có thể mang đường ảnh hoặc khóa tệp). */
    private static final Set<String> FORBIDDEN_FIELDS = Set.of(
            "phone", "ownerId", "version", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt", "documents",
            "openTime", "closeTime", "createdAt", "updatedAt", "submittedAt",
            "image", "images", "imageUrl", "logoUrl", "coverImageUrl", "imagePath", "imageKey", "fileKey",
            "storageKey", "fileUrl", "searchText", "deletedAt", "logoKey", "coverKey", "logo_url", "cover_image_url");

    /** Đường của một món trong thực đơn, nơi {@code description} được phép. */
    private static final Pattern MENU_DISH = Pattern.compile("\\$\\.categories\\[\\d+]\\.dishes\\[\\d+]");

    /** Chuỗi trông như đường ảnh hoặc tên tệp trong kho. */
    private static final Pattern FILE_LIKE = Pattern.compile("(?i)(/image(\\?|$)|\\.(png|jpe?g|webp|pdf)$)");

    private PublicResponseAssertions() {
    }

    /** Khẳng định {@code json} không chứa trường nội bộ, đường ảnh hay khóa tệp. */
    public static void assertNoInternalFields(JsonNode json) {
        List<String> violations = new ArrayList<>();
        walk(json, "$", "", violations);
        assertThat(violations).as("trường không được có trong phản hồi công khai").isEmpty();
    }

    private static void walk(JsonNode node, String path, String field, List<String> violations) {
        if (node.isObject()) {
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                String name = entry.getKey();
                String child = path + "." + name;
                if (FORBIDDEN_FIELDS.contains(name)
                        || (name.equals("description") && !MENU_DISH.matcher(path).matches() && !path.equals("$"))) {
                    violations.add(child);
                }
                walk(entry.getValue(), child, name, violations);
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                walk(node.get(i), path + "[" + i + "]", field, violations);
            }
        } else if (node.isString() && !field.equals("icon") && FILE_LIKE.matcher(node.asString()).find()) {
            violations.add(path + " (chuỗi trông như đường ảnh hoặc tên tệp)");
        }
    }
}
