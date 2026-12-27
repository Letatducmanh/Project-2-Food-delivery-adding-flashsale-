import type { FlashSaleSession, ServerClock } from "@/features/flash-sale/api/types"
import { FlashCountdown } from "@/features/flash-sale/components/FlashCountdown"
import { useServerCountdown } from "@/features/flash-sale/hooks/useServerCountdown"
import { openingAt } from "@/features/flash-sale/sessionView"

const DAY_SECONDS = 24 * 60 * 60

/**
 * Đồng hồ của một phiên. Máy chủ mở và đóng phiên trễ vài giây, nên hết giờ mà trạng thái chưa đổi thì nói đúng việc
 * đang diễn ra thay vì "Đã hết hạn".
 */
export function SessionCountdown({ session, clock }: { session: FlashSaleSession; clock: ServerClock }) {
  return session.status === "ACTIVE" ? (
    <FlashCountdown
      variant="flash"
      size="sm"
      label="Kết thúc sau"
      expiredText="Phiên đang kết thúc"
      expiresAt={session.endAt}
      clock={clock}
    />
  ) : (
    <OpeningCountdown startAt={session.startAt} clock={clock} />
  )
}

function OpeningCountdown({ startAt, clock }: { startAt: string; clock: ServerClock }) {
  const { remainingSeconds } = useServerCountdown(startAt, clock)
  if (remainingSeconds >= DAY_SECONDS) {
    return <p className="text-sm leading-5 text-foreground-muted tabular-nums">{openingAt(startAt)}</p>
  }
  return (
    <FlashCountdown
      size="sm"
      label="Mở sau"
      urgentText="Sắp mở"
      expiredText="Đang mở phiên…"
      expiresAt={startAt}
      clock={clock}
    />
  )
}
