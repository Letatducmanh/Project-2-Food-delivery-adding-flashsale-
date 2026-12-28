import type { MenuCategory } from "@/features/merchant-menu-categories/api/types"
import { http } from "@/lib/http"

// Danh mục món của chính quán (specs/005-thuc-don/contracts/menu-api.md mục 1), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/restaurants/me/menu-categories"

/** Mọi danh mục theo thứ tự khách thấy; không phân trang. */
export async function listMenuCategories(): Promise<MenuCategory[]> {
  const { data } = await http.get<MenuCategory[]>(BASE)
  return data
}

/** Danh mục mới đứng cuối. */
export async function createMenuCategory(name: string): Promise<MenuCategory> {
  const { data } = await http.post<MenuCategory>(BASE, { name })
  return data
}

export async function renameMenuCategory(id: number, name: string): Promise<MenuCategory> {
  const { data } = await http.put<MenuCategory>(`${BASE}/${id}`, { name })
  return data
}

/** `categoryIds`: toàn bộ mã theo thứ tự mới. */
export async function reorderMenuCategories(categoryIds: number[]): Promise<MenuCategory[]> {
  const { data } = await http.put<MenuCategory[]>(`${BASE}/order`, { categoryIds })
  return data
}

/** Món thuộc danh mục không bị xóa, chỉ mất danh mục. */
export async function deleteMenuCategory(id: number): Promise<void> {
  await http.delete(`${BASE}/${id}`)
}
