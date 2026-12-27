import type {
  MerchantOrderDetail,
  MerchantOrderPage,
  MerchantOrderSummary,
  OrderAction,
  Received,
} from "@/features/merchant-orders/api/types"
import type { MerchantOrdersTab } from "@/features/merchant-orders/merchantOrdersParams"
import type { OrderDetail } from "@/features/orders/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Quán xử lý đơn (specs/008-order-service/contracts/merchant-order-api.md), qua instance Axios duy nhất.

const BASE = "/api/order-service/merchant/orders"

function received<T extends object>(data: T): Received<T> {
  return { ...data, receivedAt: performance.now() }
}

/** `GET /pending` (sắp hết hạn trước) hoặc `GET /in-progress` (đơn cũ trước). `page` tính từ 0. */
export async function listMerchantOrders(tab: MerchantOrdersTab, page: number, size: number): Promise<MerchantOrderPage> {
  const { data } = await http.get<Page<MerchantOrderSummary>>(`${BASE}/${tab}`, { params: { page, size } })
  return received(data)
}

/** `GET /{id}`: xem được ở mọi trạng thái; không có đơn `404`, đơn của quán khác `403`. */
export async function getMerchantOrder(id: number): Promise<MerchantOrderDetail> {
  const { data } = await http.get<OrderDetail>(`${BASE}/${id}`)
  return received(data)
}

/** `POST /{id}/{bước}`; chỉ `reject` có thân. Trả đơn ở trạng thái mới. */
export async function postOrderAction(id: number, action: OrderAction, reason?: string): Promise<MerchantOrderDetail> {
  const body = action === "reject" ? { reason } : undefined
  const { data } = await http.post<OrderDetail>(`${BASE}/${id}/${action}`, body)
  return received(data)
}
