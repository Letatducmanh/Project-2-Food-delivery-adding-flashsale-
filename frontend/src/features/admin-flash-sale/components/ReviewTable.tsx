import { PriceTag } from "@/components/PriceTag"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import type { AdminRegistration } from "@/features/admin-flash-sale/api/types"
import { canReview, type ReviewTask } from "@/features/admin-flash-sale/sessionRules"
import { AdminTable } from "@/features/admin-shared/components/AdminTable"
import { REJECT_BUTTON, TABLE_CELL } from "@/features/admin-shared/styles"
import type { SessionStatus } from "@/features/merchant-flash-sale/api/types"
import { RegisteredDish, RegisteredPortions } from "@/features/merchant-flash-sale/components/RegistrationCells"
import { registrationNotes } from "@/features/merchant-flash-sale/registrationView"

const COLUMNS = [
  { title: "Món", width: "w-[28%]" },
  { title: "Giá sale", width: "w-[15%]" },
  { title: "Số suất", width: "w-[16%]" },
  { title: "Trạng thái", width: "w-[20%]" },
] as const

export interface ReviewTableProps {
  items: AdminRegistration[]
  /** Trạng thái mới nhất đã biết của phiên. */
  sessionStatus: SessionStatus
  busy: boolean
  /** Đang gửi một thao tác. */
  locked: boolean
  onDecide: (task: ReviewTask, button: HTMLElement) => void
}

export function ReviewTable({ items, sessionStatus, busy, locked, onDecide }: ReviewTableProps) {
  return (
    <AdminTable columns={COLUMNS} busy={busy}>
      {items.map((item) => (
        <tr key={item.id} className="border-t border-border">
          <td className={TABLE_CELL}>
            <RegisteredDish item={item} note={item.restaurantName} />
          </td>
          <td className={TABLE_CELL}>
            <PriceTag
              amount={item.salePrice}
              originalAmount={item.originalPrice}
              discountPercent={item.discountPercent}
              size="sm"
              // Giá sale một dòng, giá gốc và phần trăm giảm cùng ở dòng dưới.
              className="flex [&>span:first-child]:w-full"
            />
          </td>
          <td className={TABLE_CELL}>
            <RegisteredPortions item={item} />
          </td>
          <td className={TABLE_CELL}>
            <div className="flex flex-col items-start gap-1">
              <StatusBadge domain="flashSaleItem" value={item.status} />
              {registrationNotes({ ...item, sessionStatus }).map((note) => (
                <p key={note} className="text-sm leading-5 wrap-anywhere text-foreground-muted">
                  {note}
                </p>
              ))}
            </div>
          </td>
          <td className={TABLE_CELL}>
            {canReview(item.status, sessionStatus) ? (
              <div className="flex justify-end gap-3">
                <Button
                  variant="outline"
                  className={REJECT_BUTTON}
                  disabled={locked}
                  onClick={(event) => onDecide({ kind: "reject", item }, event.currentTarget)}
                >
                  <span>
                    Từ chối <span className="sr-only">{item.dishName}</span>
                  </span>
                </Button>
                <Button disabled={locked} onClick={(event) => onDecide({ kind: "approve", item }, event.currentTarget)}>
                  <span>
                    Duyệt <span className="sr-only">{item.dishName}</span>
                  </span>
                </Button>
              </div>
            ) : null}
          </td>
        </tr>
      ))}
    </AdminTable>
  )
}
