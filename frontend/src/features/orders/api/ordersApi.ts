import { http } from "@/lib/http"
import type { OrderDetail, PlaceOrderBody } from "@/features/orders/api/types"

// Đơn hàng của khách hàng (specs/008-order-service/contracts/order-api.md; 009 contracts/api-usage.md).
// Đi qua instance Axios duy nhất; giao diện không tính tiền, chỉ gửi `expectedTotal` là tổng đang hiển thị.

const BASE = "/api/order-service/orders"

/**
 * O1: `POST /orders` kèm header `Idempotency-Key` (D105). `201` đơn mới, `200` khóa đã dùng với cùng thân
 * (trả lại đơn cũ); cả hai trả `OrderDetail`.
 */
export async function placeOrder(body: PlaceOrderBody, key: string): Promise<OrderDetail> {
  const { data } = await http.post<OrderDetail>(BASE, body, { headers: { "Idempotency-Key": key } })
  return data
}
