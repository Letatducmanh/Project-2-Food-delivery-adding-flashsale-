import type { RefundsPlace } from "@/features/admin-refunds/adminRefundsParams"
import { listRefunds } from "@/features/admin-refunds/api/adminRefundsApi"
import type { RefundStatus, RefundView } from "@/features/admin-refunds/api/types"
import { useFilteredList, useQueueList, type QueueList } from "@/features/admin-shared/hooks/useQueueList"
import { useAdmin } from "@/features/auth/hooks/useAdmin"

/** Tiền tố của mọi danh sách lệnh hoàn; có `userId` để đổi tài khoản không lẫn dữ liệu. */
export function adminRefundsKey(userId: number | null) {
  return ["admin-refunds", userId] as const
}

export function refundListKey(userId: number | null, status: RefundStatus) {
  return [...adminRefundsKey(userId), status] as const
}

/** Lệnh chưa hoàn được; chỉ `AdminLayout` gọi. `place`: chỗ đang đứng ở trang hoàn tiền, `null` khi ở trang khác. */
export function useFailedRefunds(place: RefundsPlace | null): QueueList<RefundView> {
  const { userId } = useAdmin()
  return useQueueList(
    refundListKey(userId, "FAILED"),
    (page, size) => listRefunds("FAILED", page, size),
    place?.status === "FAILED" ? place.page : null
  )
}

/** Danh sách của hai bộ lọc còn lại. Đang xem "Chưa hoàn được" thì không hỏi: khung đã có. */
export function useOtherRefunds({ status, page }: RefundsPlace): QueueList<RefundView> {
  const { userId } = useAdmin()
  // Khóa riêng cho lúc không dùng, để không chạm vào dữ liệu của khung.
  const key = status === "FAILED" ? ["admin-refunds-unused"] : refundListKey(userId, status)
  return useFilteredList(key, (from, size) => listRefunds(status, from, size), page, { enabled: status !== "FAILED" })
}
