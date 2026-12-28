import { Button } from "@/components/ui/button"
import type { RefundStatus, RefundView } from "@/features/admin-refunds/api/types"
import { refundReasonLabel } from "@/features/admin-refunds/refundRules"
import { AdminTable } from "@/features/admin-shared/components/AdminTable"
import { TABLE_CELL } from "@/features/admin-shared/styles"
import { formatDateTime, formatMoney } from "@/lib/format"

const COLUMNS = [
  { title: "Đơn", width: "w-[23%]" },
  { title: "Số tiền", width: "w-[12%]" },
  { title: "Lý do hoàn", width: "w-[20%]" },
  { title: "Số lần thử", width: "w-[10%]" },
] as const

export interface RefundTableProps {
  refunds: RefundView[]
  /** Bộ lọc đang xem: "Đã hoàn tiền" có cột giờ hoàn thay cho cột lỗi, chỉ "Chưa hoàn được" có nút. */
  status: RefundStatus
  busy: boolean
  /** Đang gửi một thao tác. */
  locked: boolean
  onRetry: (refund: RefundView, button: HTMLElement) => void
}

export function RefundTable({ refunds, status, busy, locked, onRetry }: RefundTableProps) {
  const failed = status === "FAILED"
  const done = status === "SUCCESS"
  const last = { title: done ? "Hoàn lúc" : "Lỗi gần nhất", width: failed ? "w-[21%]" : "w-[35%]" }
  return (
    <AdminTable columns={[...COLUMNS, last]} actions={failed} busy={busy}>
      {refunds.map((refund) => (
        <tr key={refund.refundId} className="border-t border-border">
          <td className={TABLE_CELL}>
            <p className="font-semibold wrap-anywhere">{refund.orderCode}</p>
            <p className="text-sm leading-5 text-foreground-muted tabular-nums">Yêu cầu lúc {formatDateTime(refund.requestedAt)}</p>
          </td>
          <td className={`${TABLE_CELL} font-semibold tabular-nums`}>{formatMoney(refund.amount)}</td>
          <td className={`${TABLE_CELL} wrap-anywhere`}>{refundReasonLabel(refund.reason)}</td>
          <td className={`${TABLE_CELL} tabular-nums`}>{refund.retryCount}</td>
          {done ? (
            <td className={`${TABLE_CELL} tabular-nums`}>{refund.completedAt ? formatDateTime(refund.completedAt) : null}</td>
          ) : (
            <td className={`${TABLE_CELL} wrap-anywhere text-foreground-muted`}>{refund.lastError ?? "Chưa có lỗi"}</td>
          )}
          {failed ? (
            <td className={`${TABLE_CELL} text-right`}>
              {refund.status === "FAILED" ? (
                <Button disabled={locked} onClick={(event) => onRetry(refund, event.currentTarget)}>
                  <span>
                    Chạy lại <span className="sr-only">{refund.orderCode}</span>
                  </span>
                </Button>
              ) : null}
            </td>
          ) : null}
        </tr>
      ))}
    </AdminTable>
  )
}
