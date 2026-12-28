import type { CreateDishBody, EditDishBody, MerchantDish } from "@/features/merchant-dishes/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Món của chính quán (specs/005-thuc-don/contracts/menu-api.md), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/restaurants/me/dishes"

/** Hai yêu cầu có ảnh tới 5 MB: hạn chung 15 giây không đủ khi mạng chậm. */
const UPLOAD_TIMEOUT_MS = 60_000

/** Đường 6: món ở mọi trạng thái, mã tăng dần. `page` tính từ 0, `size` tối đa 100. */
export async function listMerchantDishes(page: number, size: number): Promise<Page<MerchantDish>> {
  const { data } = await http.get<Page<MerchantDish>>(BASE, { params: { page, size } })
  return data
}

/** Đường 8. */
export async function getMerchantDish(id: number): Promise<MerchantDish> {
  const { data } = await http.get<MerchantDish>(`${BASE}/${id}`)
  return data
}

/** Đường 14: ảnh ở mọi trạng thái, cần token. */
export async function getMerchantDishImage(id: number): Promise<Blob> {
  const { data } = await http.get<Blob>(`${BASE}/${id}/image`, { responseType: "blob" })
  return data
}

// `postForm`, `putForm`: `http.post` với FormData bị đổi thành JSON vì `Content-Type` mặc định, mất ảnh.

/** Đường 7. Không có `Idempotency-Key`: gửi hai lần là hai món. */
export async function createDish({ name, description, price, categoryId, image }: CreateDishBody): Promise<MerchantDish> {
  const form = new FormData()
  form.set("name", name)
  form.set("description", description)
  form.set("price", String(price))
  if (categoryId !== null) form.set("categoryId", String(categoryId))
  form.set("image", image)
  const { data } = await http.postForm<MerchantDish>(BASE, form, { timeout: UPLOAD_TIMEOUT_MS })
  return data
}

/** Đường 9: tên, mô tả, ảnh. */
export async function editDish(id: number, { version, name, description, image }: EditDishBody): Promise<MerchantDish> {
  const form = new FormData()
  form.set("version", String(version))
  form.set("name", name)
  form.set("description", description)
  if (image !== null) form.set("image", image)
  const { data } = await http.putForm<MerchantDish>(`${BASE}/${id}`, form, { timeout: UPLOAD_TIMEOUT_MS })
  return data
}

/** Đường 10. */
export async function changeDishPrice(id: number, body: { version: number; price: number }): Promise<MerchantDish> {
  const { data } = await http.put<MerchantDish>(`${BASE}/${id}/price`, body)
  return data
}

/** Đường 11: `categoryId` luôn có mặt, `null` là bỏ danh mục. */
export async function changeDishCategory(id: number, body: { version: number; categoryId: number | null }): Promise<MerchantDish> {
  const { data } = await http.put<MerchantDish>(`${BASE}/${id}/category`, body)
  return data
}

/** Đường 12: không cần `version`. */
export async function setDishAvailability(id: number, available: boolean): Promise<MerchantDish> {
  const { data } = await http.put<MerchantDish>(`${BASE}/${id}/availability`, { available })
  return data
}

/** Đường 13: xóa được ở mọi trạng thái, không khôi phục. */
export async function deleteDish(id: number): Promise<void> {
  await http.delete(`${BASE}/${id}`)
}
