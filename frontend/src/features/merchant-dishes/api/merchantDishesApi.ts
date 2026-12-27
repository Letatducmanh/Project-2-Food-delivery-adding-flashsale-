import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Món của chính quán (specs/005-thuc-don/contracts/menu-api.md), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/restaurants/me/dishes"

/** Đường 6: món ở mọi trạng thái, mã tăng dần. `page` tính từ 0, `size` tối đa 100. */
export async function listMerchantDishes(page: number, size: number): Promise<Page<MerchantDish>> {
  const { data } = await http.get<Page<MerchantDish>>(BASE, { params: { page, size } })
  return data
}
