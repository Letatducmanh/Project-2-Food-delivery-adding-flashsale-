// Địa chỉ của khu món ăn trong trang chủ quán. Hàm thuần; giá trị sai → mặc định.

const BASE = "/nha-hang/mon-an"

/** Trang của danh sách món (`?trang=`), tính từ 1. */
export function parseDishesPage(search: URLSearchParams): number {
  const page = search.get("trang")
  return page !== null && /^[1-9]\d{0,8}$/.test(page) ? Number(page) : 1
}

function withPage(path: string, page: number): string {
  return page > 1 ? `${path}?trang=${page}` : path
}

export function merchantDishesPath(page = 1): string {
  return withPage(BASE, page)
}

export function addDishPath(): string {
  return `${BASE}/them`
}

/** `page`: trang danh sách đang đứng, để từ trang sửa quay về đúng chỗ. */
export function editDishPath(id: number, page = 1): string {
  return withPage(`${BASE}/${id}/sua`, page)
}
