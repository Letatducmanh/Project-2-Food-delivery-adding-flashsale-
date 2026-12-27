import { StatusBadge } from "@/components/StatusBadge"
import type { FlashSaleSession, ServerClock } from "@/features/flash-sale/api/types"
import { ActiveItemCard, UpcomingItemCard } from "@/features/flash-sale/components/SaleItemCards"
import { SessionCountdown } from "@/features/flash-sale/components/SessionCountdown"
import { useServerCountdown } from "@/features/flash-sale/hooks/useServerCountdown"
import { sessionWindow } from "@/features/flash-sale/sessionView"

/** Một phiên ở `/flash-sale`: đang mở là lưới 4 cột có nút mua; sắp mở là lưới 3 cột thẻ ngang, nhẹ hơn. */
export function SessionBlock({ session, clock }: { session: FlashSaleSession; clock: ServerClock }) {
  const active = session.status === "ACTIVE"
  const locked = useServerCountdown(session.endAt, clock).status === "expired"
  const titleId = `phien-${session.sessionId}`

  return (
    <section
      aria-labelledby={titleId}
      className="flex flex-col gap-5 rounded-card border border-border bg-surface p-5"
    >
      <div className="flex min-h-9 items-center justify-between gap-4">
        <div className="flex min-w-0 flex-wrap items-center gap-x-3 gap-y-1">
          <h2 id={titleId} className="text-xl leading-7 font-semibold">
            {session.name}
          </h2>
          <StatusBadge domain="flashSaleSession" value={session.status} />
          <p className="text-base leading-6 text-foreground-muted tabular-nums">
            {sessionWindow(session.startAt, session.endAt)}
          </p>
        </div>
        <div className="shrink-0">
          <SessionCountdown session={session} clock={clock} />
        </div>
      </div>

      {session.items.length === 0 ? (
        <p className="py-6 text-center text-base leading-6 text-foreground-muted">
          {session.itemsAvailable
            ? "Phiên này chưa có món nào."
            : "Chưa tải được món của phiên này. Trang sẽ tự thử lại."}
        </p>
      ) : (
        <ul className={active ? "grid grid-cols-4 gap-4" : "grid grid-cols-3 gap-4"}>
          {session.items.map((item) => (
            <li key={item.itemId}>
              {active ? <ActiveItemCard item={item} locked={locked} /> : <UpcomingItemCard item={item} />}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
