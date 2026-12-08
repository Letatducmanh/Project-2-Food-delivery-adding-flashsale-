import type { CuisineType } from "@/features/restaurants/api/types"

// Trạng thái trang chủ và trang tìm kiếm trên địa chỉ trang (research.md D107, data-model.md mục 4).
// Hàm thuần: đọc `URLSearchParams` → tham số đã kiểm; ghi tham số → `URLSearchParams` (bỏ giá trị mặc định).
// Giá trị sai → mặc định (FR-008).

export const KEYWORD_MIN = 2
export const KEYWORD_MAX = 150
/** Giá trong bộ lọc: tối đa 18 chữ số như hợp đồng 006; thêm điều kiện nằm trong số nguyên an toàn của JavaScript. */
const PRICE_DIGITS_MAX = 18

/** Bỏ U+0000, chuẩn hóa NFC, gộp khoảng trắng, cắt hai đầu. */
export function normalizeKeyword(raw: string): string {
  return raw.replaceAll("\u0000", "").normalize("NFC").replace(/\s+/g, " ").trim()
}

/** Độ dài tính theo điểm mã (không theo đơn vị UTF-16 như `String.length` hay thuộc tính `maxLength` của HTML). */
export function keywordLength(text: string): number {
  return Array.from(text).length
}

/** Nơi DUY NHẤT quyết định từ khóa hợp lệ: 2–150 điểm mã sau chuẩn hóa (FR-015). */
export function isValidKeyword(raw: string): boolean {
  const length = keywordLength(normalizeKeyword(raw))
  return length >= KEYWORD_MIN && length <= KEYWORD_MAX
}

// ---------- Đọc giá trị đơn ----------

function parsePage(value: string | null): number {
  if (value === null || !/^[1-9]\d{0,8}$/.test(value)) return 1
  return Number(value)
}

function parseSlug(value: string | null): string | null {
  const trimmed = value?.trim() ?? ""
  return trimmed === "" ? null : trimmed
}

function parsePrice(value: string | null): number | null {
  if (value === null) return null
  const result = parsePriceInput(value)
  return result.ok ? result.value : null
}

export type PriceInputResult = { ok: true; value: number | null } | { ok: false }

/**
 * Kiểm ô giá của bộ lọc: trống → không lọc; số nguyên từ 0, tối đa 18 chữ số và là số nguyên an toàn → giá trị;
 * còn lại → lỗi (FR-015). Dùng chung cho URL và biểu mẫu.
 */
export function parsePriceInput(text: string): PriceInputResult {
  const trimmed = text.trim()
  if (trimmed === "") return { ok: true, value: null }
  if (!new RegExp(`^\\d{1,${PRICE_DIGITS_MAX}}$`).test(trimmed)) return { ok: false }
  const value = Number(trimmed)
  return Number.isSafeInteger(value) ? { ok: true, value } : { ok: false }
}

/** Trang trên URL tính từ 1; API tính từ 0. */
export function toApiPage(page: number): number {
  return page - 1
}

// ---------- Trang chủ ----------

export interface HomeParams {
  cuisine: string | null
  page: number
}

export function parseHomeParams(search: URLSearchParams): HomeParams {
  return { cuisine: parseSlug(search.get("loai")), page: parsePage(search.get("trang")) }
}

export function toHomeSearch(params: HomeParams): URLSearchParams {
  const out = new URLSearchParams()
  if (params.cuisine) out.set("loai", params.cuisine)
  if (params.page > 1) out.set("trang", String(params.page))
  return out
}

/** Đổi loại hình → về trang 1; chỉ đổi trang → giữ loại hình. */
export function applyHomeChange(prev: HomeParams, change: Partial<HomeParams>): HomeParams {
  if ("cuisine" in change) return { cuisine: change.cuisine ?? null, page: 1 }
  return { ...prev, ...change }
}

// ---------- Trang tìm kiếm ----------

export type SearchTab = "quan" | "mon"

export interface SearchParams {
  q: string | null
  cuisine: string | null
  minPrice: number | null
  maxPrice: number | null
  tab: SearchTab
  /** Trang của tab đang mở. */
  page: number
}

export function parseSearchParams(search: URLSearchParams): SearchParams {
  const rawQ = search.get("q")
  const q = rawQ !== null && isValidKeyword(rawQ) ? normalizeKeyword(rawQ) : null
  let minPrice = parsePrice(search.get("gia-tu"))
  let maxPrice = parsePrice(search.get("gia-den"))
  if (minPrice !== null && maxPrice !== null && maxPrice < minPrice) {
    minPrice = null
    maxPrice = null
  }
  return {
    q,
    cuisine: parseSlug(search.get("loai")),
    minPrice,
    maxPrice,
    tab: search.get("tab") === "mon" ? "mon" : "quan",
    page: parsePage(search.get("trang")),
  }
}

export function toSearchSearch(params: SearchParams): URLSearchParams {
  const out = new URLSearchParams()
  if (params.q) out.set("q", params.q)
  if (params.cuisine) out.set("loai", params.cuisine)
  if (params.minPrice !== null) out.set("gia-tu", String(params.minPrice))
  if (params.maxPrice !== null) out.set("gia-den", String(params.maxPrice))
  if (params.tab === "mon") out.set("tab", "mon")
  if (params.page > 1) out.set("trang", String(params.page))
  return out
}

/** Đổi từ khóa, bộ lọc hay tab → về trang 1; chỉ đổi trang → giữ phần còn lại. */
export function applySearchChange(prev: SearchParams, change: Partial<SearchParams>): SearchParams {
  const keys = Object.keys(change) as Array<keyof SearchParams>
  const onlyPage = keys.every((key) => key === "page")
  return { ...prev, ...change, page: onlyPage ? (change.page ?? prev.page) : 1 }
}

// ---------- Loại hình ----------

/** Danh sách loại hình chưa tải xong: trang CHƯA gửi yêu cầu lọc theo loại. */
export const CUISINE_PENDING: unique symbol = Symbol("cuisine-pending")

/**
 * Đối chiếu `loai` trên URL với danh sách `/cuisine-types` đã tải: khớp `slug` → slug; không khớp → `null`
 * (bỏ qua về "tất cả", không gửi lên server); danh sách chưa tải → `CUISINE_PENDING`. Không có `loai` → `null` ngay.
 */
export function resolveCuisine(
  loai: string | null,
  cuisineTypes: readonly CuisineType[] | undefined
): string | null | typeof CUISINE_PENDING {
  if (loai === null) return null
  if (cuisineTypes === undefined) return CUISINE_PENDING
  return cuisineTypes.some((type) => type.slug === loai) ? loai : null
}
