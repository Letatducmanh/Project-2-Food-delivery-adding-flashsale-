import { useQueryClient } from "@tanstack/react-query"
import { useState } from "react"
import { approveDocument, approveRestaurant, rejectDocument, rejectRestaurant } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import type { PendingDocumentsItem } from "@/features/admin-restaurants/api/types"
import { adminQueueKey, adminQueuesKey, adminRestaurantKey, adminRestaurantsKey } from "@/features/admin-restaurants/hooks/adminRestaurantKeys"
import { useAdminRestaurant } from "@/features/admin-restaurants/hooks/useAdminRestaurant"
import { needsConfirm, taskState, withoutDocument, type ReviewTask } from "@/features/admin-restaurants/reviewRules"
import { doneText } from "@/features/admin-restaurants/reviewText"
import { useDecision, type DecisionRefs } from "@/features/admin-shared/hooks/useDecision"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { ApprovalStatus, DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import type { Page } from "@/features/restaurants/api/types"

export interface ViewedFile {
  restaurantId: number
  document: DocumentView
}

export interface ReviewOptions extends DecisionRefs {
  /**
   * Hồ sơ trang chi tiết đang hiện. Trang danh sách không truyền: hồ sơ được theo dõi trong lúc hộp thoại mở, và câu báo kèm
   * tên quán.
   */
  restaurant?: RestaurantView
}

/** Quyết định về giấy tờ và hồ sơ, dựng trên khuôn chung `useDecision`, kèm hộp xem tệp. */
export function useReview({ restaurant, ...refs }: ReviewOptions) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()
  // Giữ lại sau khi đóng để chữ không mất lúc hộp mờ dần.
  const [file, setFile] = useState<ViewedFile | null>(null)
  /** Giấy máy chủ đã nhận xử lý: tải lại chưa được thì cũng không cho bấm nữa. */
  const [handled, setHandled] = useState<ReadonlySet<number>>(new Set())

  const decision = useDecision<ReviewTask, RestaurantView, RestaurantView | void>(
    {
      errorContext: "adminRestaurant",
      rootKey: adminRestaurantsKey(userId),
      listsKey: adminQueuesKey(userId),
      detailKey: (task) => adminRestaurantKey(userId, task.restaurantId),
      useLatest: (watching) => {
        const { data } = useAdminRestaurant(restaurant ? null : (watching?.restaurantId ?? null))
        return restaurant ?? data
      },
      taskState: (task, latest) => taskState(task, latest, userId),
      doneText,
      subject: (task) => (restaurant ? undefined : task.restaurantName),
      /** Duyệt, từ chối hồ sơ trả về hồ sơ mới; duyệt, từ chối giấy thì không. */
      send: async (task, reason) => {
        switch (task.kind) {
          case "approve-document":
            return approveDocument(task.restaurantId, task.document.id)
          case "reject-document":
            return rejectDocument(task.restaurantId, task.document.id, reason)
          case "approve-profile":
            return approveRestaurant(task.restaurantId)
          case "reject-profile":
            return rejectRestaurant(task.restaurantId, reason)
        }
      },
      onSent: async (task, updated) => {
        if (updated) queryClient.setQueryData(adminRestaurantKey(userId, task.restaurantId), updated)
        if (!("document" in task)) return
        const { id } = task.document
        setHandled((ids) => new Set(ids).add(id))
        // Máy chủ đã nhận: bỏ khỏi hàng chờ ngay, để số đếm và danh sách cùng giảm mà không chờ lượt tải lại.
        queryClient.setQueriesData<Page<PendingDocumentsItem>>(
          { queryKey: adminQueueKey(userId, "documents") },
          (page) => page && withoutDocument(page, task.restaurantId, id)
        )
        // Phản hồi là giấy, không phải hồ sơ; giấy cũ cùng loại cũng vừa đổi nên phải đọc lại cả hồ sơ.
        if (restaurant) await queryClient.refetchQueries({ queryKey: adminRestaurantKey(userId, restaurant.id), type: "active" })
      },
    },
    refs
  )

  return {
    ...decision,
    file,
    handled,
    /** Bắt đầu một quyết định; hỏi lại khi không còn đường lui. */
    start: (next: ReviewTask, profile: ApprovalStatus, button: HTMLElement) => decision.start(next, needsConfirm(next.kind, profile), button),
    view(next: ViewedFile, button: HTMLElement) {
      if (decision.openViewer(button)) setFile(next)
    },
  }
}

export type Review = ReturnType<typeof useReview>
