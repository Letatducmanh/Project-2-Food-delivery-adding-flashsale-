const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/

/** Mã món trên đường dẫn: số nguyên dương an toàn; sai → `null`, không gọi máy chủ. */
export function parseItemId(raw: string | undefined): number | null {
  if (!raw || !/^[1-9]\d{0,15}$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}

/** Mã lượt giữ: UUID dạng chuẩn, trả về chữ thường; sai → `null`. */
export function parseReservationId(raw: string | undefined): string | null {
  const id = raw?.toLowerCase()
  return id && UUID.test(id) ? id : null
}
