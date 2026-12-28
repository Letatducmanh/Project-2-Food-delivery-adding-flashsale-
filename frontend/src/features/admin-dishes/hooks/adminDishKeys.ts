// Khóa truy vấn của khu duyệt món; có `userId` để đổi tài khoản không lẫn dữ liệu.

/** Tiền tố chung của danh sách và chi tiết. Ảnh nằm riêng để tải lại dữ liệu không tải lại ảnh. */
export function adminDishesKey(userId: number | null) {
  return ["admin-dishes", userId] as const
}

export function adminDishListsKey(userId: number | null) {
  return [...adminDishesKey(userId), "list"] as const
}

export function adminDishQueueKey(userId: number | null) {
  return [...adminDishListsKey(userId), "queue"] as const
}

export function restaurantDishesKey(userId: number | null, restaurantId: number | null) {
  return [...adminDishListsKey(userId), "restaurant", restaurantId] as const
}

export function adminDishKey(userId: number | null, id: number | null) {
  return [...adminDishesKey(userId), "detail", id] as const
}
