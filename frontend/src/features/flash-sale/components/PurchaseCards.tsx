import { CalendarClock, CircleX, SearchX, ShoppingBag, Ticket, TriangleAlert } from "lucide-react"
import type { ReactNode } from "react"
import { Link } from "react-router"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { Button } from "@/components/ui/button"
import type { ServerClock } from "@/features/flash-sale/api/types"
import { DishRow } from "@/features/flash-sale/components/DishRow"
import { SessionCountdown } from "@/features/flash-sale/components/SessionCountdown"
import { StatusCard } from "@/features/flash-sale/components/StatusCard"
import { StockText } from "@/features/flash-sale/components/StockText"
import { otherItems, type EntryState, type FoundItem } from "@/features/flash-sale/purchaseView"
import { formatMoney } from "@/lib/format"
import { gatewayUrl } from "@/lib/imageUrls"

function OtherItemsButton() {
  return (
    <Button asChild>
      <Link to="/flash-sale">Xem món khác</Link>
    </Button>
  )
}

function Actions({ children }: { children: ReactNode }) {
  return <div className="grid auto-cols-fr grid-flow-col gap-4">{children}</div>
}

function Price({ amount }: { amount: number }) {
  return <span className="text-base leading-6 font-bold text-flash tabular-nums">{formatMoney(amount)}</span>
}

/** Thẻ hết suất (ảnh 06). */
export function SoldOutCard({ found: { session, item } }: { found: FoundItem }) {
  const others = otherItems(session, item.itemId)
  return (
    <StatusCard icon={ShoppingBag} title="Đã hết suất" description="Món này vừa được mua hết. Bạn chưa bị trừ tiền.">
      <div className="rounded-control bg-muted p-4">
        <DishRow
          dimmed
          imageUrl={item.imageUrl}
          name={item.dishName}
          note={item.restaurantName}
          aside={
            <>
              <span className="text-base leading-6 font-semibold text-foreground-muted tabular-nums">{formatMoney(item.salePrice)}</span>
              <span className="text-sm leading-5 font-medium text-foreground-muted">Hết suất</span>
            </>
          }
        />
      </div>
      <Actions>
        <OtherItemsButton />
        <Button asChild variant="outline">
          <Link to="/">Về trang chủ</Link>
        </Button>
      </Actions>
      {others.length > 0 ? (
        <section aria-labelledby="con-suat" className="flex flex-col gap-3 border-t border-border pt-6">
          <h2 id="con-suat" className="text-base leading-6 font-semibold">
            Còn suất trong phiên này
          </h2>
          <ul className="grid grid-cols-2 gap-4">
            {others.map((other) => (
              <li key={other.itemId}>
                <Link
                  to={`/flash-sale/mua/${other.itemId}`}
                  className="flex h-full items-center gap-3 rounded-control border border-border p-3 transition-colors hover:border-input focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
                >
                  <ImageWithFallback src={gatewayUrl(other.imageUrl)} alt="" className="size-16 shrink-0 rounded-control" />
                  <span className="flex min-w-0 flex-col gap-0.5">
                    <span className="line-clamp-2 text-sm leading-5 font-semibold">{other.dishName}</span>
                    <Price amount={other.salePrice} />
                    {other.remaining !== undefined ? (
                      <span className="text-sm leading-5">
                        <StockText remaining={other.remaining} />
                      </span>
                    ) : null}
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
    </StatusCard>
  )
}

export function UpcomingCard({ found: { session, item }, clock }: { found: FoundItem; clock: ServerClock }) {
  return (
    <StatusCard icon={CalendarClock} title="Phiên chưa mở" description="Trang sẽ tự cập nhật khi phiên mở.">
      <div className="flex justify-center">
        <SessionCountdown session={session} clock={clock} />
      </div>
      <div className="rounded-control bg-muted p-4">
        <DishRow
          imageUrl={item.imageUrl}
          name={item.dishName}
          note={item.restaurantName}
          aside={<Price amount={item.salePrice} />}
        />
      </div>
      <Actions>
        <OtherItemsButton />
      </Actions>
    </StatusCard>
  )
}

const CLOSED = {
  notFound: { icon: SearchX, title: "Không tìm thấy món Flash Sale này", description: "Món không tồn tại hoặc phiên đã kết thúc." },
  ended: { icon: CalendarClock, title: "Phiên đã kết thúc", description: "Bạn có thể xem các phiên khác." },
  withdrawn: { icon: CircleX, title: "Món đã ngừng bán", description: "Món này đã ngừng bán trong phiên." },
  notLoaded: { icon: TriangleAlert, title: "Chưa tải được món này", description: "Trang sẽ tự thử lại." },
} as const

export function ClosedCard({ reason }: { reason: keyof typeof CLOSED }) {
  return (
    <StatusCard {...CLOSED[reason]}>
      <Actions>
        <OtherItemsButton />
      </Actions>
    </StatusCard>
  )
}

/** Thẻ thay cho biểu mẫu khi vào trang mà chưa mua được. */
export function EntryCard({ state, found, clock }: { state: Exclude<EntryState, "open">; found?: FoundItem; clock: ServerClock }) {
  if (state === "upcoming") return found ? <UpcomingCard found={found} clock={clock} /> : null
  if (state === "soldOut") return found ? <SoldOutCard found={found} /> : null
  return <ClosedCard reason={state} />
}

export function AlreadyReservedCard({ reservationId }: { reservationId?: string }) {
  return (
    <StatusCard icon={Ticket} title="Bạn đã giữ suất món này rồi" description="Mỗi món chỉ mua được một lần trong phiên.">
      <Actions>
        {reservationId ? (
          <Button asChild>
            <Link to={`/flash-sale/giu-suat/${reservationId}`}>Xem suất đang giữ</Link>
          </Button>
        ) : (
          <Button asChild>
            <Link to="/don-hang">Đơn của tôi</Link>
          </Button>
        )}
        <Button asChild variant="outline">
          <Link to="/flash-sale">Xem món khác</Link>
        </Button>
      </Actions>
    </StatusCard>
  )
}
