import { Link } from "react-router"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { sessionWindow } from "@/features/flash-sale/sessionView"
import type { MerchantSession } from "@/features/merchant-flash-sale/api/types"
import { registerDishPath } from "@/features/merchant-flash-sale/merchantFlashSaleParams"

/** Các phiên còn nhận đăng ký, lưới hai cột. */
export function OpenSessionList({ sessions }: { sessions: MerchantSession[] }) {
  return (
    <ul className="grid grid-cols-2 gap-6">
      {sessions.map((session) => (
        <li key={session.id} className="flex items-center justify-between gap-4 rounded-card border border-border bg-surface px-6 py-5">
          <div className="flex min-w-0 flex-col gap-1">
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
              <h3 className="min-w-0 text-lg leading-7 font-semibold break-words">{session.name}</h3>
              <StatusBadge domain="flashSaleSession" value={session.status} />
            </div>
            <p className="text-sm leading-5 text-foreground-muted tabular-nums">{sessionWindow(session.startAt, session.endAt)}</p>
          </div>
          <Button asChild>
            <Link to={registerDishPath(session.id)}>
              Đăng ký món <span className="sr-only">vào {session.name}</span>
            </Link>
          </Button>
        </li>
      ))}
    </ul>
  )
}
