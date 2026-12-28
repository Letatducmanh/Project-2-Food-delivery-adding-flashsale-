import { Link } from "react-router"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { adminSessionPath, type SessionsPlace } from "@/features/admin-flash-sale/adminFlashSaleParams"
import type { AdminSession } from "@/features/admin-flash-sale/api/types"
import { isEditable } from "@/features/admin-flash-sale/sessionRules"
import { AdminTable } from "@/features/admin-shared/components/AdminTable"
import { REJECT_BUTTON, TABLE_CELL } from "@/features/admin-shared/styles"
import { sessionWindow } from "@/features/flash-sale/sessionView"

const COLUMNS = [
  { title: "Phiên", width: "w-[22%]" },
  { title: "Khung giờ", width: "w-[23%]" },
  { title: "Trạng thái", width: "w-[19%]" },
] as const

export interface SessionTableProps {
  sessions: AdminSession[]
  /** Chỗ đang đứng, để trang duyệt đăng ký quay về đúng chỗ. */
  place: SessionsPlace
  busy: boolean
  /** Đang gửi một thao tác. */
  locked: boolean
  onEdit: (session: AdminSession, button: HTMLElement) => void
  onCancel: (session: AdminSession, button: HTMLElement) => void
}

export function SessionTable({ sessions, place, busy, locked, onEdit, onCancel }: SessionTableProps) {
  return (
    <AdminTable columns={COLUMNS} busy={busy}>
      {sessions.map((session) => {
        const { id, name, startAt, endAt, status, cancelReason } = session
        const editable = isEditable(status)
        return (
          <tr key={id} className="border-t border-border">
            <td className={TABLE_CELL}>
              <span className="line-clamp-2 font-semibold wrap-anywhere" title={name}>
                {name}
              </span>
            </td>
            <td className={`${TABLE_CELL} tabular-nums`}>{sessionWindow(startAt, endAt)}</td>
            <td className={TABLE_CELL}>
              <div className="flex flex-col items-start gap-1">
                <StatusBadge domain="flashSaleSession" value={status} />
                {cancelReason ? <p className="text-sm leading-5 wrap-anywhere text-foreground-muted">Lý do: {cancelReason}</p> : null}
              </div>
            </td>
            <td className={TABLE_CELL}>
              <div className="flex justify-end gap-3">
                <Button asChild variant={editable ? "default" : "outline"}>
                  <Link to={adminSessionPath(id, place)}>
                    <span>
                      Xem đăng ký <span className="sr-only">{name}</span>
                    </span>
                  </Link>
                </Button>
                {editable ? (
                  <>
                    <Button variant="outline" disabled={locked} onClick={(event) => onEdit(session, event.currentTarget)}>
                      <span>
                        Sửa <span className="sr-only">{name}</span>
                      </span>
                    </Button>
                    <Button variant="outline" className={REJECT_BUTTON} disabled={locked} onClick={(event) => onCancel(session, event.currentTarget)}>
                      <span>
                        Hủy phiên <span className="sr-only">{name}</span>
                      </span>
                    </Button>
                  </>
                ) : null}
              </div>
            </td>
          </tr>
        )
      })}
    </AdminTable>
  )
}
