import { useQueryClient } from "@tanstack/react-query"
import { retryRefund } from "@/features/admin-refunds/api/adminRefundsApi"
import type { RefundView } from "@/features/admin-refunds/api/types"
import { adminRefundsKey, refundListKey } from "@/features/admin-refunds/hooks/useRefunds"
import { refundOutcome, withRefund } from "@/features/admin-refunds/refundRules"
import { useDecision, type DecisionRefs } from "@/features/admin-shared/hooks/useDecision"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { Page } from "@/features/restaurants/api/types"

/**
 * Chạy lại một lệnh hoàn, dựng trên khuôn chung `useDecision`. Đây là thao tác chuyển tiền: chỉ báo đã hoàn khi máy chủ nói
 * `SUCCESS`, không suy ra từ việc lệnh rời danh sách, nên không theo dõi lệnh trong lúc hộp đang mở.
 */
export function useRefundRetry(refs: DecisionRefs) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()

  return useDecision<RefundView, never, RefundView>(
    {
      errorContext: "adminRefund",
      rootKey: adminRefundsKey(userId),
      listsKey: adminRefundsKey(userId),
      detailKey: () => adminRefundsKey(userId),
      useLatest: () => undefined,
      taskState: () => "open",
      doneText: (task) => refundOutcome({ ...task, status: "SUCCESS" }).text,
      outcome: (_task, updated) => refundOutcome(updated),
      closeWhenUnclear: true,
      // Câu đọc từ phản hồi đã có mã đơn; tên này chỉ đứng trước các câu lỗi.
      subject: (task) => task.orderCode,
      send: (task) => retryRefund(task.refundId),
      // Máy chủ đã nhận: số đếm và danh sách đổi ngay, không chờ lượt tải lại.
      onSent: (_task, updated) => {
        queryClient.setQueriesData<Page<RefundView>>({ queryKey: refundListKey(userId, "FAILED") }, (page) => page && withRefund(page, "FAILED", updated))
      },
    },
    refs
  )
}

export type RefundRetry = ReturnType<typeof useRefundRetry>
