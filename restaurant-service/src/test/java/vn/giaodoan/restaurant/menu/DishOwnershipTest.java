package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US1, FR-003, SC-007, scenario 7: món của quán khác, món không tồn tại và mã không phải số 64 bit hợp lệ cho CÙNG một
 * phản hồi {@code 404 DISH_NOT_FOUND} (cùng {@code code} và {@code message}), nên không đoán được mã món của người khác.
 */
class DishOwnershipTest extends MenuIntegrationTest {

    /** Thân lỗi bỏ {@code timestamp} và {@code traceId} (khác nhau mỗi lần), để so hai trường hợp. */
    private static String comparableBody(Response response) {
        JsonNode body = response.json();
        return body.get("code").asString() + "|" + body.get("message").asString() + "|" + body.has("errors");
    }

    private Dish aDishOfAnotherOwner() {
        approvedRestaurantOf(OWNER);
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        return dishes().dish(other).create();
    }

    @Test
    void anotherOwnersDishViewIs404WithTheSameBodyAsAMissingDish() {
        Dish foreign = aDishOfAnotherOwner();

        Response foreignDish = get(dishUrl(foreign.getId()), owner());
        Response missingDish = get(dishUrl(foreign.getId() + 1000), owner());

        assertError(foreignDish, 404, "DISH_NOT_FOUND");
        assertError(missingDish, 404, "DISH_NOT_FOUND");
        assertThat(comparableBody(foreignDish)).isEqualTo(comparableBody(missingDish));
        assertThat(foreignDish.json().get("message").asString())
                .isEqualTo(missingDish.json().get("message").asString());
    }

    @Test
    void anotherOwnersDishImageIs404WithTheSameBodyAsAMissingDish() {
        Dish foreign = aDishOfAnotherOwner();

        Response foreignImage = get(dishUrl(foreign.getId()) + "/image", owner());
        Response missingImage = get(dishUrl(foreign.getId() + 1000) + "/image", owner());

        assertError(foreignImage, 404, "DISH_NOT_FOUND");
        assertError(missingImage, 404, "DISH_NOT_FOUND");
        assertThat(comparableBody(foreignImage)).isEqualTo(comparableBody(missingImage));
        assertThat(foreignImage.header("Content-Type")).startsWith("application/json");
    }

    @Test
    void theRealOwnerStillSeesTheDishAndTheImage() {
        Dish foreign = aDishOfAnotherOwner();

        assertThat(get(dishUrl(foreign.getId()), otherOwner()).status()).isEqualTo(200);
        assertThat(get(dishUrl(foreign.getId()) + "/image", otherOwner()).status()).isEqualTo(200);
    }

    @ParameterizedTest(name = "mã món \"{0}\" cho 404 DISH_NOT_FOUND")
    @ValueSource(strings = { "abc", "0", "-1", "99999999999999999999", "1.5", "0x10", "%20" })
    void aDishIdThatIsNotAPositive64BitIntegerIsTheSame404(String id) {
        aDishOfAnotherOwner();
        Response missing = get(dishUrl(987654321L), owner());

        Response view = get(MENU_DISHES + "/" + id, owner());
        Response image = get(MENU_DISHES + "/" + id + "/image", owner());

        assertError(view, 404, "DISH_NOT_FOUND");
        assertError(image, 404, "DISH_NOT_FOUND");
        assertThat(comparableBody(view)).isEqualTo(comparableBody(missing));
        assertThat(comparableBody(image)).isEqualTo(comparableBody(missing));
    }

    @Test
    void aSoftDeletedDishOfMyOwnIsAlso404WithTheSameBody() {
        long mine = approvedRestaurantOf(OWNER).getId();
        Dish deleted = dishes().dish(mine).deleted(java.time.Instant.now()).create();
        Response missing = get(dishUrl(987654321L), owner());

        Response view = get(dishUrl(deleted.getId()), owner());
        Response image = get(dishUrl(deleted.getId()) + "/image", owner());

        assertError(view, 404, "DISH_NOT_FOUND");
        assertError(image, 404, "DISH_NOT_FOUND");
        assertThat(comparableBody(view)).isEqualTo(comparableBody(missing));
    }

    @Test
    void theListNeverContainsAnotherOwnersDishAndTheCountIsNotLeaked() {
        approvedRestaurantOf(OWNER);
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        dishes().dish(other).create();
        dishes().dish(other).create();

        JsonNode page = get(MENU_DISHES, owner()).json();

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("totalElements").asLong()).isZero();
    }
}
