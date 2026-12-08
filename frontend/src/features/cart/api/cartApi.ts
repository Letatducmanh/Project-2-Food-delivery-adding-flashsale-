import { http } from "@/lib/http"
import type { CartView } from "@/features/cart/api/types"

// Giỏ hàng của khách hàng (specs/008-order-service/contracts/cart-api.md; 009 contracts/api-usage.md C1).
// Cần đăng nhập với vai trò CUSTOMER; đi qua instance Axios duy nhất.

const BASE = "/api/order-service/cart"

/** C1: `GET /cart` → `CartView` (giỏ trống có `restaurant: null`). */
export async function getCart(): Promise<CartView> {
  const { data } = await http.get<CartView>(BASE)
  return data
}
