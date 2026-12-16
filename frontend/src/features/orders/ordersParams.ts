import type { OrderStatus } from "@/features/orders/api/types"

// Trạng thái trang "Đơn của tôi" trên địa chỉ trang (research.md D107, data-model.md mục 4).
// Hàm thuần: đọc `URLSearchParams` → tham số đã kiểm; ghi tham số → `URLSearchParams` (bỏ giá trị mặc định).
// Giá trị sai → mặc định (FR-008).

export type OrderFilterStatus = OrderStatus

/** Slug tiếng Việt không dấu → trạng thái API. Có `PENDING_PAYMENT` từ 012 (đơn VNPAY chờ thanh toán); đứng đầu để chip "Chờ thanh toán" ngay sau "Tất cả". */
export const ORDER_STATUS_SLUGS: Record<string, OrderFilterStatus> = {
  "cho-thanh-toan": "PENDING_PAYMENT",
  "cho-xac-nhan": "PENDING_CONFIRMATION",
  "da-xac-nhan": "CONFIRMED",
  "dang-chuan-bi": "PREPARING",
  "dang-giao": "DELIVERING",
  "hoan-tat": "COMPLETED",
  "da-huy": "CANCELLED",
}

/** Thứ tự chip lọc trên trang. */
export const ORDER_FILTER_STATUSES = Object.values(ORDER_STATUS_SLUGS)

const SLUG_OF: Record<OrderFilterStatus, string> = Object.fromEntries(
  Object.entries(ORDER_STATUS_SLUGS).map(([slug, status]) => [status, slug])
) as Record<OrderFilterStatus, string>

export interface OrdersParams {
  /** `null` = tất cả. */
  status: OrderFilterStatus | null
  /** Tính từ 1 (API tính từ 0). */
  page: number
}

function parsePage(value: string | null): number {
  if (value === null || !/^[1-9]\d{0,8}$/.test(value)) return 1
  return Number(value)
}

export function parseOrdersParams(search: URLSearchParams): OrdersParams {
  const slug = search.get("trang-thai")
  const status = slug !== null && Object.hasOwn(ORDER_STATUS_SLUGS, slug) ? ORDER_STATUS_SLUGS[slug]! : null
  return { status, page: parsePage(search.get("trang")) }
}

export function toOrdersSearch(params: OrdersParams): URLSearchParams {
  const out = new URLSearchParams()
  if (params.status) out.set("trang-thai", SLUG_OF[params.status])
  if (params.page > 1) out.set("trang", String(params.page))
  return out
}

/** Đổi bộ lọc trạng thái: về trang 1. */
export function withStatus(_params: OrdersParams, status: OrderFilterStatus | null): OrdersParams {
  return { status, page: 1 }
}
