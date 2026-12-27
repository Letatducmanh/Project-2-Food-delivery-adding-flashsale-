import type { ServerClock } from "@/features/flash-sale/api/types"

/**
 * Giờ máy chủ tại mốc `nowMs` (mặc định là lúc gọi, cùng gốc `performance.now()` với `receivedAt`): giờ máy chủ gửi cộng thời gian đã trôi từ
 * lúc nhận. Dữ liệu nằm trong bộ nhớ đệm vài phút vẫn cho giờ đúng. Không đọc giờ máy khách.
 */
export function serverNowAt(clock: ServerClock, nowMs = performance.now()): string | undefined {
  const sentAt = Date.parse(clock.serverTime)
  if (Number.isNaN(sentAt)) return undefined
  return new Date(sentAt + Math.max(nowMs - clock.receivedAt, 0)).toISOString()
}
