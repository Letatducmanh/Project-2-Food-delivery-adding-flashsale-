import { http } from "@/lib/http"
import type {
  CuisineType,
  DishHit,
  Menu,
  Page,
  RestaurantDetail,
  RestaurantSummary,
} from "@/features/restaurants/api/types"

// Đọc công khai của restaurant-service (009 contracts/api-usage.md mục 1, A1–A5). Không cần đăng nhập;
// đi qua instance Axios duy nhất. Tham số `null`/`undefined` không gửi.

const BASE = "/api/restaurant-service"

export interface RestaurantListParams {
  cuisine?: string | null
  q?: string | null
  minPrice?: number | null
  maxPrice?: number | null
  /** Tính từ 0 (API). */
  page: number
  size: number
}

export interface DishSearchParams extends RestaurantListParams {
  q: string
}

/** Bỏ khóa có giá trị `null`/`undefined` để Axios không gửi. */
function compact(params: object): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== null && value !== undefined) out[key] = value as string | number
  }
  return out
}

/** A1: danh sách loại hình theo thứ tự hiển thị của server; bỏ trường `icon` (D115). */
export async function getCuisineTypes(): Promise<CuisineType[]> {
  const { data } = await http.get<Array<CuisineType & { icon?: unknown }>>(`${BASE}/cuisine-types`)
  return data.map(({ id, name, slug, displayOrder }) => ({ id, name, slug, displayOrder }))
}

/** A2: quán công khai, lọc theo loại hình, từ khóa, khoảng giá món. */
export async function listRestaurants(params: RestaurantListParams): Promise<Page<RestaurantSummary>> {
  const { data } = await http.get<Page<RestaurantSummary>>(`${BASE}/restaurants`, { params: compact(params) })
  return data
}

/** A3: món tìm thấy theo từ khóa (bắt buộc). */
export async function searchDishes(params: DishSearchParams): Promise<Page<DishHit>> {
  const { data } = await http.get<Page<DishHit>>(`${BASE}/dishes`, { params: compact(params) })
  return data
}

/** A4: chi tiết quán. `404 RESTAURANT_NOT_FOUND` khi không có hoặc chưa công khai. */
export async function getRestaurant(id: number): Promise<RestaurantDetail> {
  const { data } = await http.get<RestaurantDetail>(`${BASE}/restaurants/${id}`)
  return data
}

/** A5: thực đơn công khai; nhóm `id: null` ("Món khác") đứng cuối. */
export async function getMenu(id: number): Promise<Menu> {
  const { data } = await http.get<Menu>(`${BASE}/restaurants/${id}/menu`)
  return data
}
