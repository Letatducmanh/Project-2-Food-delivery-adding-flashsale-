import { useQueryClient } from "@tanstack/react-query"
import { approveDish, rejectDish, removeDish } from "@/features/admin-dishes/api/adminDishesApi"
import type { AdminDishView, AdminRestaurantDishItem, PendingDishItem } from "@/features/admin-dishes/api/types"
import { dishTaskState, withDecision, withoutPendingDish, type DishTask } from "@/features/admin-dishes/dishReviewRules"
import { dishDoneText } from "@/features/admin-dishes/dishReviewText"
import { adminDishesKey, adminDishKey, adminDishListsKey, adminDishQueueKey, restaurantDishesKey } from "@/features/admin-dishes/hooks/adminDishKeys"
import { useAdminDish } from "@/features/admin-dishes/hooks/useAdminDish"
import { useDecision, type DecisionRefs } from "@/features/admin-shared/hooks/useDecision"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"
import type { Page } from "@/features/restaurants/api/types"

export interface DishReviewOptions extends DecisionRefs {
  /** Món trang chi tiết đang hiện. Trang danh sách không truyền: món được theo dõi trong lúc hộp thoại mở. */
  dish?: AdminDishView
}

/** Quyết định về món, dựng trên khuôn chung `useDecision`. */
export function useDishReview({ dish, ...refs }: DishReviewOptions) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()

  return useDecision<DishTask, AdminDishView, AdminDishView>(
    {
      errorContext: "adminDish",
      rootKey: adminDishesKey(userId),
      listsKey: adminDishListsKey(userId),
      detailKey: (task) => adminDishKey(userId, task.id),
      useLatest: (watching) => {
        const { data } = useAdminDish(dish ? null : (watching?.id ?? null))
        return dish ?? data
      },
      taskState: (task, latest) => dishTaskState(task, latest, userId),
      doneText: dishDoneText,
      // Câu xong việc đã có tên món.
      subject: (task, tone) => (dish || tone === "success" ? undefined : task.name),
      send: (task, reason) => {
        switch (task.kind) {
          case "approve":
            return approveDish(task.id)
          case "reject":
            return rejectDish(task.id, reason)
          case "remove":
            return removeDish(task.id, reason)
        }
      },
      onSent: (task, updated) => {
        queryClient.setQueryData(adminDishKey(userId, task.id), updated)
        // Máy chủ đã nhận: số đếm và danh sách đổi ngay, không chờ lượt tải lại.
        queryClient.setQueriesData<Page<PendingDishItem>>({ queryKey: adminDishQueueKey(userId) }, (page) => page && withoutPendingDish(page, task.id))
        const listKey = restaurantDishesKey(userId, updated.restaurant.id)
        for (const [key] of queryClient.getQueriesData({ queryKey: listKey })) {
          const status = key[listKey.length] as DishApprovalStatus | null
          queryClient.setQueryData<Page<AdminRestaurantDishItem>>(key, (page) => page && withDecision(page, status, updated))
        }
      },
    },
    refs
  )
}

export type DishReview = ReturnType<typeof useDishReview>
