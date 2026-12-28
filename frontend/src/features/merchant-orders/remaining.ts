/** Từ mốc này trở xuống thì đơn chờ xác nhận được tô gấp. */
const URGENT_SECONDS = 120

/**
 * Số giây còn lại lúc này: `confirmRemainingSeconds` chỉ đúng lúc máy chủ trả lời, nên trừ thời gian đã trôi từ
 * `receivedAt`. Dữ liệu nằm trong bộ nhớ đệm (đổi thẻ, quay lại từ chi tiết, lần hỏi lại bị lỗi) vẫn ra số đúng.
 */
export function remainingNow(seconds: number | null, receivedAt: number, nowMs = performance.now()): number {
  return Math.max((seconds ?? 0) - Math.max(nowMs - receivedAt, 0) / 1000, 0)
}

export function isUrgent(remainingSeconds: number): boolean {
  return remainingSeconds <= URGENT_SECONDS
}
