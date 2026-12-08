// Kiểu dữ liệu đọc từ API duyệt quán (specs/009-giao-dien-dat-hang-cod/data-model.md mục 1).
// Phản hồi thành công không kiểm bằng zod (tin hợp đồng 006, 007 như 003).

export type OperatingStatus = "OPEN" | "PAUSED"

/** Loại hình từ `GET /cuisine-types`; bỏ trường `icon` của API (biểu tượng lấy ở `cuisineIcons.ts`, D115). */
export interface CuisineType {
  id: number
  name: string
  slug: string
  displayOrder: number
}

export interface CuisineRef {
  id: number
  name: string
  slug: string
}

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

/** Quán trong danh sách (P1 của 006, kèm `hasLogo` của 007). */
export interface RestaurantSummary {
  id: number
  name: string
  cuisines: CuisineRef[]
  ratingAvg: number
  ratingCount: number
  deliveryFee: number
  operatingStatus: OperatingStatus
  hasLogo: boolean
}

/** Chi tiết quán (P3 của 006, kèm `hasCover`, `description` của 007). */
export interface RestaurantDetail extends RestaurantSummary {
  street: string
  ward: string
  province: string
  hasCover: boolean
  description: string | null
}

export interface MenuDish {
  id: number
  name: string
  description: string | null
  price: number
  available: boolean
}

/** `id: null` là nhóm "Món khác" (món chưa có danh mục), luôn đứng cuối. */
export interface MenuCategory {
  id: number | null
  name: string | null
  dishes: MenuDish[]
}

export interface Menu {
  restaurantId: number
  categories: MenuCategory[]
}

/** Món tìm thấy (P2 của 006). */
export interface DishHit {
  id: number
  name: string
  price: number
  available: boolean
  restaurant: { id: number; name: string; operatingStatus: OperatingStatus; deliveryFee: number }
}
