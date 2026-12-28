import { Link } from "react-router"
import { Button } from "@/components/ui/button"
import { adminDishPath } from "@/features/admin-dishes/adminDishesParams"
import type { PendingDishItem } from "@/features/admin-dishes/api/types"
import { RequestBadge } from "@/features/admin-dishes/components/RequestBadge"
import { TABLE_CELL, TABLE_HEAD } from "@/features/admin-shared/styles"
import { formatDateTime, formatMoney } from "@/lib/format"

const COLUMNS = [
  { title: "Món", width: "w-[25%]" },
  { title: "Quán", width: "w-[22%]" },
  { title: "Giá", width: "w-[11%]" },
  { title: "Yêu cầu", width: "w-[12%]" },
  { title: "Gửi lúc", width: "w-[16%]" },
] as const

export interface PendingDishTableProps {
  items: PendingDishItem[]
  /** Trang đang đứng, để trang chi tiết quay về đúng chỗ. */
  page: number
  busy: boolean
}

/** Món chờ duyệt. Quyết định nằm ở trang chi tiết, sau khi xem ảnh. */
export function PendingDishTable({ items, page, busy }: PendingDishTableProps) {
  return (
    <div className="overflow-hidden rounded-card border border-border bg-surface">
      <table className="w-full table-fixed text-left" aria-busy={busy || undefined}>
        <thead className="bg-background">
          <tr>
            {COLUMNS.map(({ title, width }) => (
              <th key={title} scope="col" className={`${width} ${TABLE_HEAD}`}>
                {title}
              </th>
            ))}
            <th scope="col" className={TABLE_HEAD}>
              <span className="sr-only">Thao tác</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.id} className="border-t border-border">
              <td className={TABLE_CELL}>
                <span className="line-clamp-2 font-semibold wrap-anywhere" title={item.name}>
                  {item.name}
                </span>
              </td>
              <td className={TABLE_CELL}>
                <span className="line-clamp-2 wrap-anywhere text-foreground-muted" title={item.restaurantName}>
                  {item.restaurantName}
                </span>
              </td>
              <td className={`${TABLE_CELL} tabular-nums`}>{formatMoney(item.price)}</td>
              <td className={TABLE_CELL}>
                <RequestBadge type={item.requestType} />
              </td>
              <td className={`${TABLE_CELL} tabular-nums`}>{formatDateTime(item.submittedAt)}</td>
              <td className={`${TABLE_CELL} text-right`}>
                <Button asChild>
                  <Link to={adminDishPath(item.id, { page })}>
                    <span>
                      Xem món <span className="sr-only">{item.name}</span>
                    </span>
                  </Link>
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
