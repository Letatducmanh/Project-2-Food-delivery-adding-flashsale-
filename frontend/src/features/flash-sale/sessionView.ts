import type { FlashSaleItem, FlashSaleSession } from "@/features/flash-sale/api/types"
import { formatDateTime, formatTime } from "@/lib/format"

/** Từ số suất này trở xuống thì số suất dùng màu cảnh báo. */
export const LOW_STOCK = 5

const HOME_ITEMS = 4

/** Món đã hết suất. Phiên sắp mở không có `remaining` nên không bao giờ là hết. */
export function isSoldOut(item: FlashSaleItem): boolean {
  return item.remaining !== undefined && item.remaining <= 0
}

/** Phiên cho dải ở trang chủ: đang mở đầu tiên, không có thì sắp mở đầu tiên. */
export function pickHomeSession(sessions: FlashSaleSession[]): FlashSaleSession | undefined {
  return sessions.find((s) => s.status === "ACTIVE") ?? sessions.find((s) => s.status === "SCHEDULED")
}

/** Tối đa bốn món cho trang chủ: còn suất đứng trước, trong mỗi nhóm giữ thứ tự máy chủ. */
export function homeItems(items: FlashSaleItem[]): FlashSaleItem[] {
  return [...items.filter((i) => !isSoldOut(i)), ...items.filter(isSoldOut)].slice(0, HOME_ITEMS)
}

/** `dd/MM/yyyy` theo giờ Việt Nam. */
function day(iso: string): string {
  return formatDateTime(iso).slice(0, 10)
}

/** Khung giờ theo giờ Việt Nam: "12:00 – 13:00, 27/12/2026"; khác ngày thì ghi đủ ngày hai đầu. */
export function sessionWindow(startAt: string, endAt: string): string {
  const [from, to] = [day(startAt), day(endAt)]
  return from === to
    ? `${formatTime(startAt)} – ${formatTime(endAt)}, ${to}`
    : `${formatTime(startAt)}, ${from} – ${formatTime(endAt)}, ${to}`
}

/** "Mở lúc 18:00, 28/12/2026" cho phiên còn xa. */
export function openingAt(startAt: string): string {
  return `Mở lúc ${formatTime(startAt)}, ${day(startAt)}`
}
