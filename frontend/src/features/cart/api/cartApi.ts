import { http } from "@/lib/http"
import type { AddToCartBody, CartView, UpdateCartLineBody } from "@/features/cart/api/types"

// Giỏ hàng của khách hàng (specs/008-order-service/contracts/cart-api.md; 009 contracts/api-usage.md C1–C5).
// Cần đăng nhập với vai trò CUSTOMER; đi qua instance Axios duy nhất. Mọi thao tác trả lại CartView đầy đủ
// (trừ xóa giỏ), giao diện ghi thẳng vào bộ nhớ truy vấn, không tự tính tiền.

const BASE = "/api/order-service/cart"

/** C1: `GET /cart` → `CartView` (giỏ trống có `restaurant: null`). */
export async function getCart(): Promise<CartView> {
  const { data } = await http.get<CartView>(BASE)
  return data
}

/** C2: `POST /cart/items` thân `{dishId, quantity, note?, replaceCart?}` → `CartView`. */
export async function addToCart(body: AddToCartBody): Promise<CartView> {
  const { data } = await http.post<CartView>(`${BASE}/items`, body)
  return data
}

/** C3: `PATCH /cart/items/{lineId}` thân `{quantity}` hoặc `{note}` (`""` để bỏ ghi chú) → `CartView`. */
export async function updateCartLine(lineId: string, body: UpdateCartLineBody): Promise<CartView> {
  const { data } = await http.patch<CartView>(`${BASE}/items/${encodeURIComponent(lineId)}`, body)
  return data
}

/** C4: `DELETE /cart/items/{lineId}` → `CartView`. */
export async function removeCartLine(lineId: string): Promise<CartView> {
  const { data } = await http.delete<CartView>(`${BASE}/items/${encodeURIComponent(lineId)}`)
  return data
}

/** C5: `DELETE /cart` → `204` (không thân). */
export async function clearCart(): Promise<void> {
  await http.delete(BASE)
}
