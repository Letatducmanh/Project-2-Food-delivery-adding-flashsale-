import { useEffect, useState } from "react"

export type CountdownStatus = "syncing" | "running" | "urgent" | "expired" | "syncError"

export interface CountdownState {
  status: CountdownStatus
  /** Số giây còn lại (làm tròn lên); 0 khi hết hạn hoặc chưa đồng bộ. */
  remainingSeconds: number
}

/** Còn ≤ 60 giây thì coi là "sắp hết". */
export const URGENT_THRESHOLD_SECONDS = 60

interface Anchor {
  /** Thời gian còn lại (ms) tại lúc nhận giờ máy chủ = expiresAt − serverNow. */
  baseMs: number
  /** Mốc `performance.now()` lúc nhận. */
  at: number
}

function makeAnchor(expiresAt: string | undefined, serverNow: string | undefined, syncError: boolean): Anchor | null {
  if (syncError || !expiresAt || !serverNow) return null
  const baseMs = Date.parse(expiresAt) - Date.parse(serverNow)
  if (Number.isNaN(baseMs)) return null
  return { baseMs, at: performance.now() }
}

/**
 * Đếm ngược không tin đồng hồ máy khách (research.md D9).
 * Còn lại = expiresAt − (serverNow + (performance.now() − mốc)).
 * `performance.now()` là đồng hồ đơn điệu nên việc chỉnh giờ máy không làm sai kết quả.
 * Thiếu `serverNow` → "syncing" (chưa đồng bộ); `syncError` → "syncError". KHÔNG bao giờ rơi về giờ máy khách
 * (không dùng Date.now(); Date.parse chỉ đọc chuỗi giờ máy chủ).
 */
export function useCountdown(
  expiresAt: string | undefined,
  serverNow: string | undefined,
  syncError = false
): CountdownState {
  const key = `${expiresAt ?? ""}|${serverNow ?? ""}|${syncError}`
  const [state, setState] = useState(() => ({ key, anchor: makeAnchor(expiresAt, serverNow, syncError) }))
  // Mốc được đặt lại mỗi khi dữ liệu từ máy chủ đổi (điều chỉnh state khi render theo tài liệu React).
  if (state.key !== key) {
    setState({ key, anchor: makeAnchor(expiresAt, serverNow, syncError) })
  }
  const anchor = state.key === key ? state.anchor : makeAnchor(expiresAt, serverNow, syncError)
  const [tick, setTick] = useState<number | null>(null)

  useEffect(() => {
    if (!anchor || anchor.baseMs <= 0) return
    const id = setInterval(() => {
      const now = performance.now()
      setTick(now)
      if (anchor.baseMs - (now - anchor.at) <= 0) clearInterval(id)
    }, 250)
    return () => clearInterval(id)
  }, [anchor])

  if (syncError) return { status: "syncError", remainingSeconds: 0 }
  if (!anchor) return { status: "syncing", remainingSeconds: 0 }

  const elapsedMs = Math.max((tick ?? anchor.at) - anchor.at, 0) // tick cũ (của mốc trước) không làm đếm lùi lại
  const remainingMs = anchor.baseMs - elapsedMs
  if (remainingMs <= 0) return { status: "expired", remainingSeconds: 0 }
  const remainingSeconds = Math.ceil(remainingMs / 1000)
  return {
    status: remainingSeconds <= URGENT_THRESHOLD_SECONDS ? "urgent" : "running",
    remainingSeconds,
  }
}

/** `mm:ss`, hoặc `hh:mm:ss` khi còn từ 1 giờ trở lên. */
export function formatCountdown(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  const hours = Math.floor(s / 3600)
  const minutes = Math.floor((s % 3600) / 60)
  const seconds = s % 60
  const two = (n: number) => String(n).padStart(2, "0")
  return hours > 0 ? `${two(hours)}:${two(minutes)}:${two(seconds)}` : `${two(minutes)}:${two(seconds)}`
}
