import { pathOnly } from "@/features/auth/roles"

// Địa chỉ của khu duyệt nhà hàng. Hàm thuần; giá trị sai → mặc định.

export type AdminRestaurantsTab = "profiles" | "documents"

export interface AdminRestaurantsParams {
  tab: AdminRestaurantsTab
  /** Tính từ 1 (API tính từ 0). */
  page: number
}

const BASE = "/quan-tri/nha-hang"
const DOCUMENTS_SLUG = "giay-moi"

export function parseAdminRestaurantsParams(search: URLSearchParams): AdminRestaurantsParams {
  const page = search.get("trang")
  return {
    tab: search.get("the") === DOCUMENTS_SLUG ? "documents" : "profiles",
    page: page !== null && /^[1-9]\d{0,8}$/.test(page) ? Number(page) : 1,
  }
}

function withPlace(path: string, tab: AdminRestaurantsTab, page: number): string {
  const search = new URLSearchParams()
  if (tab === "documents") search.set("the", DOCUMENTS_SLUG)
  if (page > 1) search.set("trang", String(page))
  const query = search.toString()
  return query ? `${path}?${query}` : path
}

/** Đường tới một thẻ và trang; bỏ giá trị mặc định. */
export function adminRestaurantsPath(tab: AdminRestaurantsTab, page = 1): string {
  return withPlace(BASE, tab, page)
}

/** `tab`, `page`: chỗ đang đứng ở danh sách, để từ trang chi tiết quay về đúng chỗ. */
export function adminRestaurantPath(id: number, tab: AdminRestaurantsTab = "profiles", page = 1): string {
  return withPlace(`${BASE}/${id}`, tab, page)
}

export function isAdminRestaurantsList(pathname: string): boolean {
  return pathOnly(pathname) === BASE
}

/** Mã quán trên địa chỉ: số nguyên dương an toàn; sai → `null`, không gọi API. */
export function parseAdminRestaurantId(raw: string | undefined): number | null {
  if (!raw || !/^[1-9]\d{0,15}$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}
