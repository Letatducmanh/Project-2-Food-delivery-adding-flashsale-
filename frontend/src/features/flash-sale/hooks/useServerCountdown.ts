import { useMemo } from "react"
import { useCountdown, type CountdownState } from "@/components/useCountdown"
import type { ServerClock } from "@/features/flash-sale/api/types"
import { serverNowAt } from "@/features/flash-sale/serverClock"

/**
 * Giờ máy chủ để neo đồng hồ tới `target`. Chỉ tính lại khi `target` hoặc dữ liệu máy chủ đổi: tính ở mỗi lần render thì
 * chuỗi đổi liên tục và `useCountdown` đặt state khi render không dứt.
 * Dùng kết quả ngay trong thành phần gọi hook; truyền xuống thành phần gắn muộn hơn thì mốc neo bị lệch.
 */
export function useServerNow(target: string | undefined, clock: ServerClock | undefined): string | undefined {
  const serverTime = clock?.serverTime
  const receivedAt = clock?.receivedAt
  return useMemo(
    () =>
      target === undefined || serverTime === undefined || receivedAt === undefined
        ? undefined
        : serverNowAt({ serverTime, receivedAt }),
    [target, serverTime, receivedAt]
  )
}

/** Đếm ngược tới `target` theo giờ máy chủ, cho chỗ cần biết trạng thái chứ không chỉ hiện đồng hồ. */
export function useServerCountdown(target: string | undefined, clock: ServerClock | undefined): CountdownState {
  return useCountdown(target, useServerNow(target, clock))
}
