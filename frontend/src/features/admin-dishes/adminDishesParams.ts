import { pathOnly } from "@/features/auth/roles"
import { parseAdminId, parsePageParam } from "@/features/admin-shared/adminParams"
import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"
import { isValidKeyword, normalizeKeyword } from "@/features/restaurants/searchParams"

// Địa chỉ của khu duyệt món. Hàm thuần; giá trị sai → mặc định.

export type AdminDishesTab = "pending" | "by-restaurant"

/** Chỗ đang đứng trong khu "Món ăn"; trang chi tiết mang theo để quay về đúng chỗ. */
export interface AdminDishesParams {
  tab: AdminDishesTab
  /** Quán đang chọn; `invalid` khi mã trên địa chỉ sai. */
  restaurant: number | "invalid" | null
  /** Bộ lọc món của quán đang chọn. */
  status: DishApprovalStatus | null
  /** Từ khóa ở bước chọn quán; giữ lại khi đã chọn để "Chọn quán khác" về đúng kết quả. */
  q: string | null
  /** Tính từ 1 (API tính từ 0). */
  page: number
}

const BASE = "/quan-tri/mon-an"
const BY_RESTAURANT_SLUG = "theo-quan"
const STATUS_SLUGS: Record<DishApprovalStatus, string> = {
  PENDING: "cho-duyet",
  APPROVED: "da-duyet",
  REJECTED: "bi-tu-choi",
  REMOVED: "da-go",
}
export const DISH_STATUSES = Object.keys(STATUS_SLUGS) as DishApprovalStatus[]

export function parseAdminDishesParams(search: URLSearchParams): AdminDishesParams {
  const page = parsePageParam(search.get("trang"))
  if (search.get("the") !== BY_RESTAURANT_SLUG) return { tab: "pending", restaurant: null, status: null, q: null, page }
  const rawRestaurant = search.get("quan")
  const restaurant = rawRestaurant === null ? null : (parseAdminId(rawRestaurant) ?? "invalid")
  const status = DISH_STATUSES.find((value) => STATUS_SLUGS[value] === search.get("trang-thai")) ?? null
  const q = search.get("q") ?? ""
  return {
    tab: "by-restaurant",
    restaurant,
    status: restaurant === null ? null : status,
    q: isValidKeyword(q) ? normalizeKeyword(q) : null,
    page,
  }
}

function withPlace(path: string, { tab, restaurant, status, q, page = 1 }: Partial<AdminDishesParams>): string {
  const search = new URLSearchParams()
  if (tab === "by-restaurant") search.set("the", BY_RESTAURANT_SLUG)
  if (typeof restaurant === "number") search.set("quan", String(restaurant))
  if (status) search.set("trang-thai", STATUS_SLUGS[status])
  if (q) search.set("q", q)
  if (page > 1) search.set("trang", String(page))
  const query = search.toString()
  return query ? `${path}?${query}` : path
}

/** Đường tới một chỗ ở trang danh sách; bỏ giá trị mặc định. */
export function adminDishesPath(place: Partial<AdminDishesParams> = {}): string {
  return withPlace(BASE, place)
}

/** `place`: chỗ đang đứng ở danh sách. */
export function adminDishPath(id: number, place: Partial<AdminDishesParams> = {}): string {
  return withPlace(`${BASE}/${id}`, place)
}

export function restaurantDishesPath(restaurant: number): string {
  return adminDishesPath({ tab: "by-restaurant", restaurant })
}

export function isAdminDishesList(pathname: string): boolean {
  return pathOnly(pathname) === BASE
}
