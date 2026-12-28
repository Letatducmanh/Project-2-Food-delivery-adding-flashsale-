export type Role = "CUSTOMER" | "MERCHANT" | "ADMIN"

/** Khu mặc định theo thứ tự ưu tiên ADMIN → MERCHANT → CUSTOMER (contracts/ui-routes.md mục 2). */
const HOME_BY_ROLE: ReadonlyArray<readonly [Role, string]> = [
  ["ADMIN", "/quan-tri/nha-hang"],
  ["MERCHANT", "/nha-hang/don-hang"],
  ["CUSTOMER", "/"],
]

/** Cắt query và hash, bỏ dấu `/` thừa ở cuối, về chữ thường (React Router khớp đường không phân biệt hoa thường). */
export function pathOnly(path: string): string {
  const end = path.search(/[?#]/)
  const bare = (end === -1 ? path : path.slice(0, end)).toLowerCase()
  return bare.length > 1 ? bare.replace(/\/+$/, "") : bare
}

function underSection(path: string, section: string): boolean {
  const bare = pathOnly(path)
  return bare === section || bare.startsWith(`${section}/`)
}

/** Khu mặc định của người dùng. Không vai trò nào biết (hoặc `roles` thiếu) → `/`. */
export function homeFor(roles: readonly string[] | null | undefined): string {
  const have = roles ?? []
  for (const [role, home] of HOME_BY_ROLE) {
    if (have.includes(role)) return home
  }
  return "/"
}

/**
 * Các khu của khách hàng: ba khu của 009 (contracts/ui-routes-delta.md mục 3) và hai khu mua Flash Sale của 016.
 * `/flash-sale` (danh sách phiên) là công khai nên không nằm ở đây.
 */
const CUSTOMER_SECTIONS = ["/gio-hang", "/thanh-toan", "/don-hang", "/flash-sale/mua", "/flash-sale/giu-suat"] as const

function underCustomerSection(path: string): boolean {
  return CUSTOMER_SECTIONS.some((section) => underSection(path, section))
}

/** Đường dẫn của khu cần đăng nhập: `/nha-hang`, `/quan-tri` và các khu khách hàng (`CUSTOMER_SECTIONS`). */
export function isGuardedPath(path: string): boolean {
  return underSection(path, "/nha-hang") || underSection(path, "/quan-tri") || underCustomerSection(path)
}

/** Chỉ để trải nghiệm; bảo mật thật do Gateway và service. */
export function canAccess(path: string, roles: readonly string[] | null | undefined): boolean {
  const have = roles ?? []
  if (underSection(path, "/nha-hang")) return have.includes("MERCHANT")
  if (underSection(path, "/quan-tri")) return have.includes("ADMIN")
  if (underCustomerSection(path)) return have.includes("CUSTOMER")
  return true
}

/** Người dùng có vai trò khách hàng (đặt món, giỏ, đơn). Chỉ để trải nghiệm. */
export function isCustomer(roles: readonly string[] | null | undefined): boolean {
  return (roles ?? []).includes("CUSTOMER")
}

/** Người dùng có vai trò chủ nhà hàng. Chỉ để trải nghiệm. */
export function isMerchant(roles: readonly string[] | null | undefined): boolean {
  return (roles ?? []).includes("MERCHANT")
}

/** Người dùng có vai trò quản trị viên. Chỉ để trải nghiệm. */
export function isAdmin(roles: readonly string[] | null | undefined): boolean {
  return (roles ?? []).includes("ADMIN")
}

const ROLE_LABELS: Record<Role, string> = {
  CUSTOMER: "Khách hàng",
  MERCHANT: "Chủ nhà hàng",
  ADMIN: "Quản trị viên",
}

/** Nhãn tiếng Việt của các vai trò đã biết, ngăn cách bằng dấu phẩy; vai trò lạ bị bỏ qua. */
export function rolesLabel(roles: readonly string[] | null | undefined): string {
  return (Object.keys(ROLE_LABELS) as Role[])
    .filter((role) => (roles ?? []).includes(role))
    .map((role) => ROLE_LABELS[role])
    .join(", ")
}
