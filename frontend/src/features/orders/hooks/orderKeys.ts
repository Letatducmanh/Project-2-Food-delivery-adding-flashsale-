import type { OrdersParams } from "@/features/orders/ordersParams"

// Khóa truy vấn đơn (data-model.md mục 9, D102): có `userId` để đổi tài khoản không lẫn dữ liệu.

export function ordersQueryKey(userId: number | null, params?: OrdersParams) {
  return params === undefined ? (["orders", userId] as const) : (["orders", userId, params] as const)
}

export function orderQueryKey(userId: number | null, id: number | null) {
  return ["order", userId, id] as const
}
