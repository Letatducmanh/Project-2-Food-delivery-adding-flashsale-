/**
 * Đếm ngược hạn quán xác nhận không dùng giờ máy khách (research.md D109, FR-032).
 * `OrderDetail` chỉ có `confirmRemainingSeconds` (không có giờ máy chủ), nên dựng cặp mốc giả ở gốc thời gian:
 * chỉ hiệu số `expiresAt − serverNow` có nghĩa. `useCountdown` neo hiệu số này vào `performance.now()`.
 * `confirmDeadline` không dùng để tính. Không đọc `Date.now()`.
 */
const EPOCH_MS = 0

export interface CountdownAnchor {
  expiresAt: string
  serverNow: string
}

/** `null`, `0` hoặc số âm → đã hết hạn. */
export function anchorFromRemaining(seconds: number | null): CountdownAnchor {
  const remainingMs = seconds !== null && seconds > 0 ? Math.round(seconds * 1000) : 0
  return {
    expiresAt: new Date(EPOCH_MS + remainingMs).toISOString(),
    serverNow: new Date(EPOCH_MS).toISOString(),
  }
}
