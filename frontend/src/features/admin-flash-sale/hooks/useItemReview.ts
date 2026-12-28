import { useQueryClient } from "@tanstack/react-query"
import { approveItem, rejectItem } from "@/features/admin-flash-sale/api/adminFlashSaleApi"
import type { AdminRegistration } from "@/features/admin-flash-sale/api/types"
import { adminFlashSaleKey, allItemsKey, flashSaleListsKey, itemListsKey, useAllItems } from "@/features/admin-flash-sale/hooks/useAdminFlashSale"
import { isEditable, reviewTaskState, withItem, type ReviewTask } from "@/features/admin-flash-sale/sessionRules"
import { reviewDoneText } from "@/features/admin-flash-sale/sessionText"
import { useDecision, type DecisionRefs } from "@/features/admin-shared/hooks/useDecision"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { RegistrationStatus } from "@/features/merchant-flash-sale/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { ADMIN_ALREADY_PROCESSED, SESSION_NOT_SCHEDULED_TEXT } from "@/lib/commerceErrors"

/** Duyệt, từ chối đăng ký của một phiên, dựng trên khuôn chung `useDecision`. */
export function useItemReview(sessionId: number, refs: DecisionRefs) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()

  return useDecision<ReviewTask, AdminRegistration[], AdminRegistration>(
    {
      errorContext: "adminFlashSale",
      rootKey: adminFlashSaleKey(userId),
      listsKey: flashSaleListsKey(userId),
      detailKey: () => allItemsKey(userId, sessionId),
      useLatest: (watching) => useAllItems(watching ? sessionId : null).data,
      taskState: (task, items) => reviewTaskState(task, items, userId),
      doneText: reviewDoneText,
      changedText: ({ item }, items) => {
        const latest = items.find((row) => row.id === item.id)
        return latest && !isEditable(latest.sessionStatus) ? SESSION_NOT_SCHEDULED_TEXT : ADMIN_ALREADY_PROCESSED
      },
      processedCodes: ["ITEM_ALREADY_REVIEWED", "SESSION_NOT_SCHEDULED"],
      subject: ({ item }, tone) => (tone === "error" ? item.dishName : undefined),
      send: ({ kind, item }, reason) => (kind === "approve" ? approveItem(item.id) : rejectItem(item.id, reason)),
      // Máy chủ đã nhận: danh sách đổi ngay, không chờ lượt tải lại.
      onSent: (_task, updated) => {
        const prefix = itemListsKey(userId, sessionId)
        for (const [key] of queryClient.getQueriesData({ queryKey: prefix })) {
          const status = key[prefix.length] as RegistrationStatus | null
          queryClient.setQueryData<Page<AdminRegistration>>(key, (page) => page && withItem(page, status, updated))
        }
      },
    },
    refs
  )
}

export type ItemReview = ReturnType<typeof useItemReview>
