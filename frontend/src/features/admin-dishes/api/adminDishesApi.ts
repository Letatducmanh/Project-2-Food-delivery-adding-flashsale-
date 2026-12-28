import type { AdminDishView, AdminRestaurantDishItem, PendingDishItem } from "@/features/admin-dishes/api/types"
import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Quản trị viên duyệt và gỡ món (specs/005-thuc-don/contracts/admin-dish-api.md), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/admin"

/** Một ảnh tới 5 MB. */
const IMAGE_TIMEOUT_MS = 60_000

/** `page` tính từ 0. Món gửi trước nằm trước. */
export async function listPendingDishes(page: number, size: number): Promise<Page<PendingDishItem>> {
  const { data } = await http.get<Page<PendingDishItem>>(`${BASE}/dishes/pending`, { params: { page, size } })
  return data
}

/** Món của một quán ở mọi trạng thái; `status` null → không lọc. `page` tính từ 0. */
export async function listDishesOfRestaurant(
  restaurantId: number,
  status: DishApprovalStatus | null,
  page: number,
  size: number
): Promise<Page<AdminRestaurantDishItem>> {
  const { data } = await http.get<Page<AdminRestaurantDishItem>>(`${BASE}/restaurants/${restaurantId}/dishes`, {
    params: status ? { status, page, size } : { page, size },
  })
  return data
}

export async function getAdminDish(id: number): Promise<AdminDishView> {
  const { data } = await http.get<AdminDishView>(`${BASE}/dishes/${id}`)
  return data
}

/** Luôn dùng đường có đăng nhập, kể cả món đã duyệt: đường công khai có bộ nhớ đệm. */
export async function getAdminDishImage(id: number, signal: AbortSignal): Promise<Blob> {
  const { data } = await http.get<Blob>(`${BASE}/dishes/${id}/image`, { responseType: "blob", timeout: IMAGE_TIMEOUT_MS, signal })
  return data
}

export async function approveDish(id: number): Promise<AdminDishView> {
  const { data } = await http.post<AdminDishView>(`${BASE}/dishes/${id}/approve`)
  return data
}

export async function rejectDish(id: number, reason: string): Promise<AdminDishView> {
  const { data } = await http.post<AdminDishView>(`${BASE}/dishes/${id}/reject`, { reason })
  return data
}

export async function removeDish(id: number, reason: string): Promise<AdminDishView> {
  const { data } = await http.post<AdminDishView>(`${BASE}/dishes/${id}/remove`, { reason })
  return data
}
