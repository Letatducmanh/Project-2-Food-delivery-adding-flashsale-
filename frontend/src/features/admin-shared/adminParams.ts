// Giá trị trên địa chỉ dùng chung cho các trang quản trị. Hàm thuần; giá trị sai → mặc định.

/** Số trang tính từ 1. */
export function parsePageParam(raw: string | null): number {
  return raw !== null && /^[1-9]\d{0,8}$/.test(raw) ? Number(raw) : 1
}

/** Mã trên địa chỉ: số nguyên dương an toàn; sai → `null`, không gọi API. */
export function parseAdminId(raw: string | null | undefined): number | null {
  if (!raw || !/^[1-9]\d{0,15}$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}
