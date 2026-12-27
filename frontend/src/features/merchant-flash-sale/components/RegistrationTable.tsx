import { ImageWithFallback } from "@/components/ImageWithFallback"
import { PriceTag } from "@/components/PriceTag"
import { StatusBadge } from "@/components/StatusBadge"
import { Skeleton } from "@/components/ui/skeleton"
import { sessionWindow } from "@/features/flash-sale/sessionView"
import type { Registration } from "@/features/merchant-flash-sale/api/types"
import { registrationNotes, type SessionInfo } from "@/features/merchant-flash-sale/registrationView"
import { formatDateTime, formatInteger } from "@/lib/format"
import { gatewayUrl } from "@/lib/imageUrls"

const COLUMNS = [
  { title: "Món", width: "w-[27%]" },
  { title: "Phiên", width: "w-[20.5%]" },
  { title: "Giá sale", width: "w-[16%]" },
  { title: "Số suất", width: "w-[15%]" },
  { title: "Trạng thái", width: "w-[21.5%]" },
] as const

const CELL = "px-3 py-4 align-middle first:pl-6 last:pr-6"
const SMALL = "text-sm leading-5 text-foreground-muted"

export interface RegistrationTableProps {
  items: Registration[]
  sessions: Map<number, SessionInfo>
  /** Còn chờ tên phiên: chưa kết luận là không biết tên. */
  sessionsPending: boolean
  /** Đang giữ tạm trang trước trong lúc tải trang mới. */
  busy: boolean
}

/** Món đã đăng ký và kết quả duyệt. Chỉ xem: đăng ký rồi thì không sửa, không rút được. */
export function RegistrationTable({ items, sessions, sessionsPending, busy }: RegistrationTableProps) {
  return (
    <div className="overflow-hidden rounded-card border border-border bg-surface">
      <table className="w-full table-fixed text-left" aria-busy={busy || undefined}>
        <thead className="bg-background">
          <tr>
            {COLUMNS.map(({ title, width }) => (
              <th key={title} scope="col" className={`${width} px-3 py-3 text-sm leading-5 font-medium text-foreground-muted first:pl-6 last:pr-6`}>
                {title}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.id} className="border-t border-border">
              <td className={CELL}>
                <div className="flex items-center gap-3">
                  <ImageWithFallback src={gatewayUrl(item.imageUrl)} alt={item.dishName} className="size-14 shrink-0 rounded-control" />
                  <span className="line-clamp-2 min-w-0 text-base leading-6 font-medium break-words">{item.dishName}</span>
                </div>
              </td>
              <td className={CELL}>
                <SessionCell item={item} session={sessions.get(item.sessionId)} pending={sessionsPending} />
              </td>
              <td className={CELL}>
                <PriceTag amount={item.salePrice} originalAmount={item.originalPrice} discountPercent={item.discountPercent} size="sm" />
              </td>
              <td className={CELL}>
                <p className="text-base leading-6 tabular-nums">{formatInteger(item.totalQuantity)} suất</p>
                <p className={`${SMALL} tabular-nums`}>Tối đa {item.maxPerCustomer} mỗi khách</p>
              </td>
              <td className={CELL}>
                <div className="flex flex-col items-start gap-1">
                  <StatusBadge domain="flashSaleItem" value={item.status} />
                  {registrationNotes(item).map((note) => (
                    <p key={note} className={`${SMALL} max-w-full break-words`}>
                      {note}
                    </p>
                  ))}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function SessionCell({ item, session, pending }: { item: Registration; session: SessionInfo | undefined; pending: boolean }) {
  return (
    <div className="flex flex-col items-start gap-1">
      {session ? (
        <p className="line-clamp-2 max-w-full text-base leading-6 break-words">{session.name}</p>
      ) : pending ? (
        <Skeleton className="h-6 w-32" />
      ) : (
        <p className="text-base leading-6 tabular-nums">Phiên #{item.sessionId}</p>
      )}
      <StatusBadge domain="flashSaleSession" value={item.sessionStatus} />
      <p className={`${SMALL} tabular-nums`}>
        {session ? sessionWindow(session.startAt, session.endAt) : `Đăng ký lúc ${formatDateTime(item.createdAt)}`}
      </p>
    </div>
  )
}
