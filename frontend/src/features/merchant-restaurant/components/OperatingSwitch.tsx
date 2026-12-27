import { useId } from "react"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { Switch } from "@/components/ui/switch"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import type { OperatingStatus } from "@/features/restaurants/api/types"

export interface OperatingSwitchProps {
  /** Đang gửi: khóa công tắc, giữ trạng thái máy chủ báo lần cuối. */
  pending: boolean
  onChange: (status: OperatingStatus) => void
}

/** Công tắc nhận đơn ở thanh trên. Chỉ có khi quán đã được duyệt; lỗi của thao tác do khung hiện ở đầu nội dung. */
export function OperatingSwitch({ pending, onChange }: OperatingSwitchProps) {
  const textId = useId()
  const { data: restaurant, isError, refetch } = useMyRestaurant()

  if (restaurant === undefined) {
    if (!isError) return <Skeleton className="h-6 w-40" />
    return (
      <div className="flex items-center gap-2 text-sm leading-5 text-foreground-muted">
        Chưa tải được trạng thái nhận đơn
        <Button variant="outline" size="sm" onClick={() => void refetch()}>
          Tải lại
        </Button>
      </div>
    )
  }
  if (restaurant?.approvalStatus !== "APPROVED") return null

  const open = restaurant.operatingStatus === "OPEN"
  return (
    <div className="flex items-center gap-2">
      <Switch
        checked={open}
        disabled={pending}
        aria-label="Nhận đơn"
        aria-describedby={textId}
        aria-busy={pending || undefined}
        onCheckedChange={(next) => onChange(next ? "OPEN" : "PAUSED")}
      />
      <span id={textId} className="text-base leading-6 font-medium whitespace-nowrap">
        {open ? "Đang nhận đơn" : "Tạm ngưng nhận đơn"}
      </span>
    </div>
  )
}
