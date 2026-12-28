import { useQueryClient } from "@tanstack/react-query"
import { cancelSession } from "@/features/admin-flash-sale/api/adminFlashSaleApi"
import type { AdminSession } from "@/features/admin-flash-sale/api/types"
import { adminFlashSaleKey, allSessionsKey, flashSaleListsKey, sessionListsKey, useAllSessions } from "@/features/admin-flash-sale/hooks/useAdminFlashSale"
import { cancelTaskState, withSession, type CancelTask } from "@/features/admin-flash-sale/sessionRules"
import { useDecision, type DecisionRefs } from "@/features/admin-shared/hooks/useDecision"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { SessionStatus } from "@/features/merchant-flash-sale/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { SESSION_NOT_SCHEDULED_TEXT } from "@/lib/commerceErrors"

/** Hủy phiên, dựng trên khuôn chung `useDecision`. */
export function useSessionCancel(refs: DecisionRefs) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()

  return useDecision<CancelTask, AdminSession[], AdminSession>(
    {
      errorContext: "adminFlashSale",
      rootKey: adminFlashSaleKey(userId),
      listsKey: flashSaleListsKey(userId),
      detailKey: () => allSessionsKey(userId, true),
      useLatest: (watching) => useAllSessions(watching !== null).data,
      taskState: cancelTaskState,
      doneText: ({ session }) => `Đã hủy phiên ${session.name}.`,
      changedText: () => SESSION_NOT_SCHEDULED_TEXT,
      processedCodes: ["SESSION_NOT_SCHEDULED"],
      renew: ({ session }, sessions) => ({ session: sessions.find((row) => row.id === session.id) ?? session }),
      subject: ({ session }, tone) => (tone === "error" ? session.name : undefined),
      send: ({ session }, reason) => cancelSession(session.id, { reason, version: session.version }),
      onSent: (_task, updated) => replaceSession(queryClient, userId, updated),
    },
    refs
  )
}

export type SessionCancel = ReturnType<typeof useSessionCancel>

/** Máy chủ đã nhận: danh sách đổi ngay, không chờ lượt tải lại. */
export function replaceSession(queryClient: ReturnType<typeof useQueryClient>, userId: number | null, updated: AdminSession) {
  const prefix = sessionListsKey(userId)
  for (const [key] of queryClient.getQueriesData({ queryKey: prefix })) {
    const status = key[prefix.length] as SessionStatus | null
    queryClient.setQueryData<Page<AdminSession>>(key, (page) => page && withSession(page, status, updated))
  }
}
