import { useMutation, useQueryClient } from "@tanstack/react-query"
import { useEffect, useRef, useState } from "react"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { postOrderAction } from "@/features/merchant-orders/api/merchantOrdersApi"
import type { MerchantOrderDetail, MerchantOrderPage, OrderAction } from "@/features/merchant-orders/api/types"
import { merchantOrderKey, merchantOrderListsKey } from "@/features/merchant-orders/hooks/merchantOrderKeys"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

/** Đơn đổi trạng thái thì nút bước sau hiện đúng chỗ nút cũ: khóa một lúc để cú bấm nhắm nút cũ không nhảy thêm bước. */
const NEXT_STEP_LOCK_MS = 1000

export interface UseOrderActionOptions {
  onDone?: (order: MerchantOrderDetail) => void
  onFailed: (error: ApiError, action: OrderAction) => void
}

/**
 * Đổi trạng thái MỘT đơn, dùng chung cho danh sách và chi tiết; gắn theo đơn (`key={order.id}`).
 * Lượt hỏi đang chạy bị hủy trước khi gửi và một lần nữa khi có kết quả (nhịp 5 giây có thể chen vào trong lúc gửi), để
 * phản hồi cũ về muộn không ghi đè trạng thái mới. Lỗi thì tải lại đơn và danh sách, không tự gửi lại.
 * `status`: trạng thái đang hiện trên màn hình.
 */
export function useOrderAction({ id, status }: Pick<MerchantOrderDetail, "id" | "status">, { onDone, onFailed }: UseOrderActionOptions) {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  const orderKey = merchantOrderKey(userId, id)
  const listsKey = merchantOrderListsKey(userId)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  /** Trạng thái đã hiện đủ lâu; khác `status` nghĩa là đơn vừa đổi (tự bấm, tab khác, tự hủy). */
  const [settled, setSettled] = useState(status)
  useEffect(() => {
    if (settled === status) return
    const timer = setTimeout(() => setSettled(status), NEXT_STEP_LOCK_MS)
    return () => clearTimeout(timer)
  }, [settled, status])

  const cancelReads = () =>
    Promise.all([queryClient.cancelQueries({ queryKey: orderKey }), queryClient.cancelQueries({ queryKey: listsKey })])

  const mutation = useMutation({
    mutationFn: ({ action, reason }: { action: OrderAction; reason?: string }) => postOrderAction(id, action, reason),
    onMutate: cancelReads,
    onSuccess: async (order) => {
      await cancelReads()
      onDone?.(order)
      queryClient.setQueryData(orderKey, order)
      // Dòng của đơn trong danh sách nhận ngay trạng thái máy chủ vừa trả, khỏi hiện nút cũ trong lúc chờ tải lại.
      queryClient.setQueriesData<MerchantOrderPage>({ queryKey: listsKey }, (page) =>
        page && { ...page, content: page.content.map((row) => (row.id === id ? { ...row, status: order.status } : row)) }
      )
      void queryClient.invalidateQueries({ queryKey: listsKey })
    },
    onError: (raw, { action }) => {
      void queryClient.invalidateQueries({ queryKey: orderKey })
      void queryClient.invalidateQueries({ queryKey: listsKey })
      onFailed(normalizeAxiosError(raw), action)
    },
    onSettled: () => {
      busy.current = false
    },
  })

  return {
    run(action: OrderAction, reason?: string) {
      if (busy.current) return
      busy.current = true
      mutation.mutate({ action, reason })
    },
    /** Bước đang gửi, `null` khi không gửi gì. */
    pending: mutation.isPending ? mutation.variables.action : null,
    /** Khóa mọi nút đổi trạng thái của đơn. */
    locked: mutation.isPending || settled !== status,
  }
}
