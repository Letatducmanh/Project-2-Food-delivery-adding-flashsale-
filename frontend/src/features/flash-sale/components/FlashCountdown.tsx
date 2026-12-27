import { CountdownTimer, type CountdownTimerProps } from "@/components/CountdownTimer"
import type { ServerClock } from "@/features/flash-sale/api/types"
import { useServerNow } from "@/features/flash-sale/hooks/useServerCountdown"

export type FlashCountdownProps = Omit<CountdownTimerProps, "serverNow"> & {
  /** Giờ máy chủ của lần tải `/sessions`; chưa có thì hiện trạng thái chờ đồng bộ. */
  clock?: ServerClock
}

/** `CountdownTimer` neo theo giờ máy chủ hiện tại, đúng cả khi dữ liệu lấy từ bộ nhớ đệm. */
export function FlashCountdown({ clock, ...props }: FlashCountdownProps) {
  const serverNow = useServerNow(props.expiresAt, clock)
  return <CountdownTimer {...props} serverNow={serverNow} />
}
