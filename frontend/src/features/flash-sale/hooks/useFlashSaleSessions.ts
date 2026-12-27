import { useQuery } from "@tanstack/react-query"
import { getSessions } from "@/features/flash-sale/api/flashSaleApi"

/** Nhịp hỏi lại danh sách phiên: trang Flash Sale nhanh, trang chủ thưa hơn. */
export const SESSIONS_POLL_MS = 5_000
export const HOME_SESSIONS_POLL_MS = 15_000

/** Danh sách phiên; số suất luôn lấy từ máy chủ. Tab ẩn thì ngừng hỏi, tab hiện lại thì hỏi ngay. */
export function useFlashSaleSessions(pollMs: number) {
  return useQuery({
    queryKey: ["flash-sale", "sessions"],
    queryFn: getSessions,
    refetchInterval: pollMs,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: "always",
  })
}
