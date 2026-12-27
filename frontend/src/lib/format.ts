const MONEY_FORMAT = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 0 })

const TIME_ZONE = "Asia/Ho_Chi_Minh"

const DATE_TIME_FORMAT = new Intl.DateTimeFormat("vi-VN", {
  timeZone: TIME_ZONE,
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
})

/** Số nguyên có dấu chấm ngăn nhóm ba chữ số, không đơn vị: `1.000`. */
export function formatInteger(value: number): string {
  return MONEY_FORMAT.format(value)
}

/** Tiền là số nguyên đồng; hiển thị `45.000₫`, không bao giờ có phần thập phân. */
export function formatMoney(amountDong: number): string {
  return `${MONEY_FORMAT.format(Math.round(amountDong))}₫`
}

/** Thời gian máy chủ là UTC (ISO); hiển thị `dd/MM/yyyy HH:mm` theo múi giờ Asia/Ho_Chi_Minh. */
export function formatDateTime(isoUtc: string): string {
  const date = new Date(isoUtc)
  if (Number.isNaN(date.getTime())) return ""
  const parts: Record<string, string> = {}
  for (const part of DATE_TIME_FORMAT.formatToParts(date)) {
    parts[part.type] = part.value
  }
  return `${parts.day}/${parts.month}/${parts.year} ${parts.hour}:${parts.minute}`
}

/** Giờ `HH:mm` (24 giờ) theo múi giờ Asia/Ho_Chi_Minh, cùng cách đổi với `formatDateTime` (tiến trình đơn). */
export function formatTime(isoUtc: string): string {
  const date = new Date(isoUtc)
  if (Number.isNaN(date.getTime())) return ""
  const parts: Record<string, string> = {}
  for (const part of DATE_TIME_FORMAT.formatToParts(date)) {
    parts[part.type] = part.value
  }
  return `${parts.hour}:${parts.minute}`
}

/** Điểm đánh giá một chữ số thập phân (dấu phẩy) kèm số lượt: `4,5 (120)`. */
export function formatRating(score: number, count: number): string {
  return `${score.toFixed(1).replace(".", ",")} (${count})`
}
