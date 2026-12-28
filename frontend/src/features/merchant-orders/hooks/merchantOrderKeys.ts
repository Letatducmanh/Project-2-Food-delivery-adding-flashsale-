import type { MerchantOrdersTab } from "@/features/merchant-orders/merchantOrdersParams"

// Khóa truy vấn đơn của quán; có `userId` để đổi tài khoản không lẫn dữ liệu.

/** Tiền tố chung của mọi trang ở cả hai danh sách. */
export function merchantOrderListsKey(userId: number | null) {
  return ["merchant-orders", userId] as const
}

export function merchantOrderListKey(userId: number | null, tab: MerchantOrdersTab, page: number) {
  return ["merchant-orders", userId, tab, page] as const
}

export function merchantOrderKey(userId: number | null, id: number | null) {
  return ["merchant-order", userId, id] as const
}
