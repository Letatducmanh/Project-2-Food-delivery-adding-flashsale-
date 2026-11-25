package vn.giaodoan.restaurant.restaurant;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.storage.StoredFile;

/**
 * Phần ghi DB của việc nộp hồ sơ, trong MỘT giao dịch hẹp (research.md D2). Là bean riêng để {@code @Transactional}
 * có hiệu lực: {@link MerchantRestaurantService#submit} kiểm tra và ghi tệp NGOÀI giao dịch rồi mới gọi bean này.
 * Việc xóa tệp khi rollback được đăng ký ở bên trong giao dịch này: mọi lỗi (kể cả vi phạm {@code uq_restaurants_owner}
 * do hai yêu cầu đồng thời) kết thúc bằng không còn tệp nào của lần nộp. Không ghi sự kiện.
 */
@Component
public class RestaurantSubmitWriter {

    /** Dữ liệu chữ đã kiểm tra và chuẩn hóa của nhà hàng mới. */
    public record NewRestaurant(String name, String phone, String street, String ward, String province,
            long deliveryFee, List<Short> cuisineIds) {
    }

    /** Một giấy tờ mới: loại, tên gốc đã làm sạch và tệp đã ghi vào kho. */
    public record NewDocument(DocumentType type, String originalName, StoredFile file) {
    }

    /** Những gì đã ghi, để dựng phản hồi mà không đọc lại. */
    public record Created(Restaurant restaurant, List<RestaurantCuisine> cuisines, List<RestaurantDocument> documents) {
    }

    private final RestaurantRepository restaurants;
    private final RestaurantCuisineRepository restaurantCuisines;
    private final RestaurantDocumentRepository documents;
    private final DocumentStorage storage;

    public RestaurantSubmitWriter(RestaurantRepository restaurants, RestaurantCuisineRepository restaurantCuisines,
            RestaurantDocumentRepository documents, DocumentStorage storage) {
        this.restaurants = restaurants;
        this.restaurantCuisines = restaurantCuisines;
        this.documents = documents;
        this.storage = storage;
    }

    @Transactional
    public Created write(long ownerId, NewRestaurant data, List<NewDocument> files) {
        // Đăng ký trước mọi thao tác DB: dù lỗi ở đâu trong giao dịch, rollback sẽ xóa các tệp đã ghi.
        List<String> keys = files.stream().map(file -> file.file().key()).toList();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    keys.forEach(storage::delete);
                }
            }
        });

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        // saveAndFlush: vi phạm uq_restaurants_owner (hai yêu cầu đồng thời) lộ ra ngay tại đây
        Restaurant restaurant = restaurants.saveAndFlush(Restaurant.newPending(ownerId, data.name(), data.phone(),
                data.street(), data.ward(), data.province(), data.deliveryFee(), now));

        List<RestaurantCuisine> cuisines = new ArrayList<>();
        for (int i = 0; i < data.cuisineIds().size(); i++) {
            cuisines.add(restaurantCuisines.save(
                    new RestaurantCuisine(restaurant.getId(), data.cuisineIds().get(i), (short) (i + 1))));
        }

        List<RestaurantDocument> saved = new ArrayList<>();
        for (NewDocument file : files) {
            saved.add(documents.save(RestaurantDocument.pending(restaurant.getId(), file.type(), file.originalName(),
                    file.file().key(), file.file().contentType(), (int) file.file().sizeBytes(), now)));
        }
        return new Created(restaurant, cuisines, saved);
    }
}
