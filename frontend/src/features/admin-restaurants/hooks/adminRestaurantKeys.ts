import type { AdminRestaurantsTab } from "@/features/admin-restaurants/adminRestaurantsParams"

// Khóa truy vấn của khu duyệt nhà hàng; có `userId` để đổi tài khoản không lẫn dữ liệu.

/** Tiền tố chung của hai hàng chờ và chi tiết. */
export function adminRestaurantsKey(userId: number | null) {
  return ["admin-restaurants", userId] as const
}

export function adminQueuesKey(userId: number | null) {
  return [...adminRestaurantsKey(userId), "queue"] as const
}

export function adminQueueKey(userId: number | null, tab: AdminRestaurantsTab) {
  return [...adminQueuesKey(userId), tab] as const
}

export function adminRestaurantKey(userId: number | null, id: number | null) {
  return [...adminRestaurantsKey(userId), "detail", id] as const
}
