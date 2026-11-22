import { Badge } from "@/components/ui/badge"
import { getStatusInfo, type StatusDomain } from "@/lib/status"

export interface StatusBadgeProps {
  domain: StatusDomain
  /** Giá trị đúng như trong cơ sở dữ liệu (ví dụ `PENDING_CONFIRMATION`). */
  value: string
  className?: string
}

/** Huy hiệu trạng thái: nhãn và tông tra từ lib/status.ts; giá trị lạ hiện nguyên chuỗi, tông trung tính. */
export function StatusBadge({ domain, value, className }: StatusBadgeProps) {
  const { label, tone } = getStatusInfo(domain, value)
  return (
    <Badge tone={tone} className={className}>
      {label}
    </Badge>
  )
}
