// Ô `datetime-local` trả chuỗi không có múi giờ. Quản trị viên luôn nhập giờ Việt Nam (UTC+7 quanh năm), dù máy đang chạy
// đặt múi giờ nào.

const OFFSET = "+07:00"
const OFFSET_MS = 7 * 60 * 60 * 1000
const LOCAL = /^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2})(:\d{2})?$/

/** Giá trị của ô → ISO-8601 kèm `+07:00`; chưa đủ hoặc không phải ngày giờ có thật thì `null`. */
export function toVietnamIso(input: string): string | null {
  const match = LOCAL.exec(input)
  if (!match) return null
  const iso = `${input}${match[3] ? "" : ":00"}${OFFSET}`
  // 30/02 được `Date` đẩy sang tháng ba: đổi ngược lại phải ra đúng ngày giờ đã nhập.
  return toVietnamInput(iso) === `${match[1]}T${match[2]}` ? iso : null
}

/** Giờ của máy chủ → giá trị của ô, tới phút. */
export function toVietnamInput(iso: string): string {
  const time = new Date(iso).getTime()
  return Number.isNaN(time) ? "" : new Date(time + OFFSET_MS).toISOString().slice(0, 16)
}
