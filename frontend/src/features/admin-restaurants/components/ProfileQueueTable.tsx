import { Link } from "react-router"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import type { PendingRestaurantItem } from "@/features/admin-restaurants/api/types"
import { adminRestaurantPath } from "@/features/admin-restaurants/adminRestaurantsParams"
import { TABLE_CELL, TABLE_HEAD } from "@/features/admin-shared/styles"
import { formatDateTime } from "@/lib/format"
import { getStatusInfo } from "@/lib/status"

const COLUMNS = [
  { title: "Quán", width: "w-[24%]" },
  { title: "Tỉnh / Thành phố", width: "w-[17%]" },
  { title: "Khai hồ sơ lúc", width: "w-[18%]" },
  { title: "Giấy tờ", width: "w-[25%]" },
] as const

export interface ProfileQueueTableProps {
  items: PendingRestaurantItem[]
  /** Trang đang đứng, để trang chi tiết quay về đúng chỗ. */
  page: number
  busy: boolean
}

/** Hồ sơ chờ duyệt. Quyết định nằm ở trang chi tiết, sau khi xem giấy. */
export function ProfileQueueTable({ items, page, busy }: ProfileQueueTableProps) {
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
              <td className={`${TABLE_CELL} break-words`}>{item.province}</td>
              <td className={`${TABLE_CELL} tabular-nums`}>{formatDateTime(item.submittedAt)}</td>
              <td className={TABLE_CELL}>
                <DocumentCounts counts={item.documentCounts} />
              </td>
              <td className={`${TABLE_CELL} text-right`}>
                <Button asChild>
                  <Link to={adminRestaurantPath(item.id, "profiles", page)}>
                    <span>
                      Xét duyệt <span className="sr-only">{item.name}</span>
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

function DocumentCounts({ counts }: { counts: PendingRestaurantItem["documentCounts"] }) {
  const rows = [
    ["APPROVED", counts.approved],
    ["PENDING", counts.pending],
    ["REJECTED", counts.rejected],
  ] as const
  return (
    <div className="flex flex-wrap gap-2">
      {rows.map(([status, count]) => {
        if (count === 0) return null
        const { label, tone } = getStatusInfo("approval", status)
        return (
          <Badge key={status} tone={tone}>
            {count} {label.toLowerCase()}
          </Badge>
        )
      })}
    </div>
  )
}
