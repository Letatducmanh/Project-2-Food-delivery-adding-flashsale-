import type { OrderStatus } from "@/features/orders/api/types"

// Trạng thái trang đơn hàng của quán trên địa chỉ trang. Hàm thuần; giá trị sai → mặc định.

/** Trùng đoạn cuối đường API của từng danh sách. */
export type MerchantOrdersTab = "pending" | "in-progress"

export interface MerchantOrdersParams {
  tab: MerchantOrdersTab
  /** Tính từ 1 (API tính từ 0). */
  page: number
}

const BASE = "/nha-hang/don-hang"
const IN_PROGRESS_SLUG = "dang-xu-ly"

export function parseMerchantOrdersParams(search: URLSearchParams): MerchantOrdersParams {
  const page = search.get("trang")
  return {
    tab: search.get("the") === IN_PROGRESS_SLUG ? "in-progress" : "pending",
    page: page !== null && /^[1-9]\d{0,8}$/.test(page) ? Number(page) : 1,
  }
}

/** Đường tới một thẻ và trang; bỏ giá trị mặc định. */
export function merchantOrdersPath(tab: MerchantOrdersTab, page = 1): string {
  const search = new URLSearchParams()
  if (tab === "in-progress") search.set("the", IN_PROGRESS_SLUG)
  if (page > 1) search.set("trang", String(page))
  const query = search.toString()
  return query ? `${BASE}?${query}` : BASE
}

export function merchantOrderPath(id: number): string {
  return `${BASE}/${id}`
}

/** Thẻ để quay về từ chi tiết. Đơn đã xong không còn ở thẻ nào: về thẻ mà đơn vừa rời. */
export function tabOfStatus(status: OrderStatus): MerchantOrdersTab {
  return status === "PENDING_PAYMENT" || status === "PENDING_CONFIRMATION" || status === "CANCELLED" ? "pending" : "in-progress"
}

/** Mã đơn trên URL: số nguyên dương an toàn; sai → `null`, không gọi API. */
export function parseMerchantOrderId(raw: string | undefined): number | null {
  if (!raw || !/^[1-9]\d{0,15}$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}
