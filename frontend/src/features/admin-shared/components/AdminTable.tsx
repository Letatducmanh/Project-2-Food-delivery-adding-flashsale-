import type { ReactNode } from "react"
import { TABLE_HEAD } from "@/features/admin-shared/styles"

export interface AdminTableProps {
  columns: ReadonlyArray<{ title: string; width: string }>
  /** Có cột nút ở cuối. */
  actions?: boolean
  /** Đang giữ tạm trang trước trong lúc tải trang mới. */
  busy: boolean
  children: ReactNode
}

/** Khung bảng của khu quản trị: viền, hàng tiêu đề, cột nút không có tên. */
export function AdminTable({ columns, actions = true, busy, children }: AdminTableProps) {
  return (
    <div className="overflow-hidden rounded-card border border-border bg-surface">
      <table className="w-full table-fixed text-left" aria-busy={busy || undefined}>
        <thead className="bg-background">
          <tr>
            {columns.map(({ title, width }) => (
              <th key={title} scope="col" className={`${width} ${TABLE_HEAD}`}>
                {title}
              </th>
            ))}
            {actions ? (
              <th scope="col" className={TABLE_HEAD}>
                <span className="sr-only">Thao tác</span>
              </th>
            ) : null}
          </tr>
        </thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  )
}
