package vn.giaodoan.restaurant.restaurant;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import vn.giaodoan.restaurant.cuisine.CuisineType;
import vn.giaodoan.restaurant.cuisine.CuisineTypeRepository;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.document.DocumentView;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;

/** Dựng {@link RestaurantView} từ thực thể (không bao giờ đưa đường dẫn lưu tệp ra ngoài). */
@Component
public class RestaurantViewMapper {

    private final RestaurantCuisineRepository restaurantCuisines;
    private final CuisineTypeRepository cuisineTypes;
    private final RestaurantDocumentRepository documents;

    public RestaurantViewMapper(RestaurantCuisineRepository restaurantCuisines, CuisineTypeRepository cuisineTypes,
            RestaurantDocumentRepository documents) {
        this.restaurantCuisines = restaurantCuisines;
        this.cuisineTypes = cuisineTypes;
        this.documents = documents;
    }

    /** Đọc loại hình và giấy tờ (trừ {@code SUPERSEDED}) của quán từ DB rồi dựng view. */
    public RestaurantView toView(Restaurant restaurant) {
        List<RestaurantCuisine> links = restaurantCuisines.findByRestaurantIdOrderByPositionAsc(restaurant.getId());
        Map<Short, CuisineType> types = cuisineTypes
                .findAllById(links.stream().map(RestaurantCuisine::getCuisineTypeId).toList()).stream()
                .collect(Collectors.toMap(CuisineType::getId, Function.identity()));
        List<RestaurantDocument> visible = documents.findByRestaurantIdAndStatusNotOrderByDocTypeAscUploadedAtDesc(
                restaurant.getId(), DocumentStatus.SUPERSEDED);
        return toView(restaurant, links, types, visible);
    }

    /**
     * Dựng view từ dữ liệu đã có trong tay (không truy vấn): dùng ngay sau khi ghi để trả về đúng thứ vừa ghi.
     * Giấy {@code SUPERSEDED} bị loại.
     */
    public RestaurantView toView(Restaurant restaurant, List<RestaurantCuisine> links, Map<Short, CuisineType> types,
            List<RestaurantDocument> allDocuments) {
        List<CuisineView> cuisines = links.stream().map(link -> {
            CuisineType type = types.get(link.getCuisineTypeId());
            return new CuisineView(type.getId(), type.getName(), type.getSlug(), type.getIcon(), link.getPosition());
        }).toList();
        List<DocumentView> documentViews = allDocuments.stream()
                .filter(document -> document.getStatus() != DocumentStatus.SUPERSEDED)
                .map(DocumentView::from).toList();
        return new RestaurantView(restaurant.getId(), restaurant.getVersion(), restaurant.getOwnerId(),
                restaurant.getName(), restaurant.getPhone(), restaurant.getStreet(), restaurant.getWard(),
                restaurant.getProvince(), restaurant.getDeliveryFee(), restaurant.getApprovalStatus(),
                restaurant.getReviewNote(), restaurant.getReviewedBy(),
                restaurant.getReviewedAt() == null ? null : restaurant.getReviewedAt().toString(),
                restaurant.getOperatingStatus(), restaurant.getCreatedAt().toString(), cuisines, documentViews,
                restaurant.getDescription(), restaurant.getLogoKey() != null, restaurant.getCoverKey() != null);
    }
}
