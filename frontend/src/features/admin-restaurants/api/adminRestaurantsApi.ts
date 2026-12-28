import type { PendingDocumentsItem, PendingRestaurantItem } from "@/features/admin-restaurants/api/types"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Quản trị viên duyệt nhà hàng (specs/004-nha-hang/contracts/restaurant-api.md mục 9 đến 16), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/admin/restaurants"

/** Một tệp tới 10 MB. */
const FILE_TIMEOUT_MS = 60_000

/** `page` tính từ 0. Hồ sơ khai trước nằm trước. */
export async function listPendingRestaurants(page: number, size: number): Promise<Page<PendingRestaurantItem>> {
  const { data } = await http.get<Page<PendingRestaurantItem>>(`${BASE}/pending`, { params: { page, size } })
  return data
}

/** `page` tính từ 0. */
export async function listPendingDocuments(page: number, size: number): Promise<Page<PendingDocumentsItem>> {
  const { data } = await http.get<Page<PendingDocumentsItem>>(`${BASE}/pending-documents`, { params: { page, size } })
  return data
}

export async function getAdminRestaurant(id: number): Promise<RestaurantView> {
  const { data } = await http.get<RestaurantView>(`${BASE}/${id}`)
  return data
}

export async function getAdminDocumentFile(restaurantId: number, documentId: number, signal: AbortSignal): Promise<Blob> {
  const { data } = await http.get<Blob>(`${BASE}/${restaurantId}/documents/${documentId}/file`, {
    responseType: "blob",
    timeout: FILE_TIMEOUT_MS,
    signal,
  })
  return data
}

// Duyệt và từ chối giấy trả về giấy, không phải hồ sơ: không trả ra để nơi gọi phải tải lại hồ sơ.

export async function approveDocument(restaurantId: number, documentId: number): Promise<void> {
  await http.post(`${BASE}/${restaurantId}/documents/${documentId}/approve`)
}

export async function rejectDocument(restaurantId: number, documentId: number, reason: string): Promise<void> {
  await http.post(`${BASE}/${restaurantId}/documents/${documentId}/reject`, { reason })
}

export async function approveRestaurant(id: number): Promise<RestaurantView> {
  const { data } = await http.post<RestaurantView>(`${BASE}/${id}/approve`)
  return data
}

export async function rejectRestaurant(id: number, reason: string): Promise<RestaurantView> {
  const { data } = await http.post<RestaurantView>(`${BASE}/${id}/reject`, { reason })
  return data
}
