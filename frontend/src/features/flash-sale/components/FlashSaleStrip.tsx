import { ChevronRight } from "lucide-react"
import { Link } from "react-router"
import type { FlashSaleItem, FlashSaleSession, ServerClock } from "@/features/flash-sale/api/types"
import { HomeItemCard } from "@/features/flash-sale/components/SaleItemCards"
import { SessionCountdown } from "@/features/flash-sale/components/SessionCountdown"
import { HOME_SESSIONS_POLL_MS, useFlashSaleSessions } from "@/features/flash-sale/hooks/useFlashSaleSessions"
import { useServerCountdown } from "@/features/flash-sale/hooks/useServerCountdown"
import { homeItems, isSoldOut, pickHomeSession } from "@/features/flash-sale/sessionView"

/**
 * Dải Flash Sale ở trang chủ. Đang tải, lỗi, không có phiên hoặc phiên không có món thì ẩn hẳn: đây là phần phụ, không
 * được để chỗ trống hay làm hỏng trang chủ.
 */
export function FlashSaleStrip() {
  const { data } = useFlashSaleSessions(HOME_SESSIONS_POLL_MS)
  const session = data ? pickHomeSession(data.sessions) : undefined
  if (!data || !session || session.items.length === 0) return null
  return <Strip session={session} clock={data} />
}

function Strip({ session, clock }: { session: FlashSaleSession; clock: ServerClock }) {
  const active = session.status === "ACTIVE"
  const ended = useServerCountdown(session.endAt, clock).status === "expired"

  /** Phiên chưa mở hoặc vừa hết giờ thì thẻ dẫn tới danh sách phiên, không dẫn tới trang mua. */
  function linkFor(item: FlashSaleItem): string | undefined {
    if (isSoldOut(item)) return undefined
    return active && !ended ? `/flash-sale/mua/${item.itemId}` : "/flash-sale"
  }

  return (
    <section
      aria-labelledby="dai-flash-sale"
      className="flex flex-col gap-4 rounded-card border border-border bg-surface p-5"
    >
      <div className="flex items-center justify-between gap-4">
        <div className="flex flex-col gap-1.5">
          <h2 id="dai-flash-sale" className="text-xl leading-7 font-bold text-flash">
            Flash Sale
          </h2>
          <div className="flex min-h-8 items-center gap-3">
            <p className="text-base leading-6">{session.name}</p>
            <SessionCountdown session={session} clock={clock} />
          </div>
        </div>
        <Link
          to="/flash-sale"
          className="inline-flex min-h-11 items-center gap-1 text-base leading-6 font-medium text-action hover:text-action-hover hover:underline"
        >
          Xem tất cả
          <ChevronRight className="size-5" aria-hidden="true" />
        </Link>
      </div>
      <ul className="grid grid-cols-4 gap-4">
        {homeItems(session.items).map((item) => (
          <li key={item.itemId}>
            <HomeItemCard item={item} to={linkFor(item)} />
          </li>
        ))}
      </ul>
    </section>
  )
}
