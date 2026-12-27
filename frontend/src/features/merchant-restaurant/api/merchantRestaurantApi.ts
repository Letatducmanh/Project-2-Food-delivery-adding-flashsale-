import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import type { OperatingStatus } from "@/features/restaurants/api/types"
import { normalizeAxiosError } from "@/lib/errors"
import { http } from "@/lib/http"

// Hồ sơ quán của chủ quán (specs/004-nha-hang/contracts/restaurant-api.md mục 3, 8), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/restaurants/me"

/** `GET /restaurants/me`; chưa nộp hồ sơ (`404 RESTAURANT_NOT_FOUND`) là một trạng thái bình thường → `null`. */
export async function getMyRestaurant(): Promise<RestaurantView | null> {
  try {
    const { data } = await http.get<RestaurantView>(BASE)
    return data
  } catch (raw) {
    const error = normalizeAxiosError(raw)
    if (error.code === "RESTAURANT_NOT_FOUND") return null
    throw error
  }
}

/** `PUT /operating-status`: trả cả hồ sơ với `version` mới. */
export async function setOperatingStatus(status: OperatingStatus): Promise<RestaurantView> {
  const { data } = await http.put<RestaurantView>(`${BASE}/operating-status`, { status })
  return data
}
