// Địa chỉ của khu Flash Sale trong trang chủ quán. Hàm thuần; giá trị sai → mặc định.

const BASE = "/nha-hang/flash-sale"

/** Trang của bảng đăng ký (`?trang=`), tính từ 1. */
export function parseRegistrationsPage(search: URLSearchParams): number {
  const page = search.get("trang")
  return page !== null && /^[1-9]\d{0,8}$/.test(page) ? Number(page) : 1
}

export function merchantFlashSalePath(page = 1): string {
  return page > 1 ? `${BASE}?trang=${page}` : BASE
}

export function registerDishPath(sessionId: number): string {
  return `${BASE}/dang-ky/${sessionId}`
}
