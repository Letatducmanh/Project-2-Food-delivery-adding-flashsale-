import { useQueryClient } from "@tanstack/react-query"
import { useEffect, useEffectEvent, useRef, useState, type RefObject } from "react"
import type { PageNotice } from "@/components/NoticeAlert"
import { approveDocument, approveRestaurant, rejectDocument, rejectRestaurant } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import type { PendingDocumentsItem } from "@/features/admin-restaurants/api/types"
import { adminQueueKey, adminQueuesKey, adminRestaurantKey, adminRestaurantsKey } from "@/features/admin-restaurants/hooks/adminRestaurantKeys"
import { useAdminRestaurant } from "@/features/admin-restaurants/hooks/useAdminRestaurant"
import { needsConfirm, taskState, withoutDocument, type ReviewTask } from "@/features/admin-restaurants/reviewRules"
import { doneText } from "@/features/admin-restaurants/reviewText"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { ApprovalStatus, DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { useFocusAfterUnlock } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import type { Page } from "@/features/restaurants/api/types"
import { ADMIN_ALREADY_PROCESSED, commerceErrorMessage } from "@/lib/commerceErrors"
import { isTransient, normalizeAxiosError, type ApiError } from "@/lib/errors"
import { cacheDelivered } from "@/lib/queryClient"

export interface ViewedFile {
  restaurantId: number
  document: DocumentView
}

export interface ReviewOptions {
  /**
   * Hồ sơ trang chi tiết đang hiện. Trang danh sách không truyền: hồ sơ được theo dõi trong lúc hộp thoại mở, và câu báo kèm
   * tên quán.
   */
  restaurant?: RestaurantView
  /** Câu báo ở đầu trang, nhận con trỏ sau mỗi thao tác. */
  noticeRef: RefObject<HTMLElement | null>
  /** Tiêu đề trang, nhận con trỏ khi nút vừa bấm không còn. */
  headingRef: RefObject<HTMLElement | null>
}

/**
 * Mọi quyết định của một trang quản trị: hỏi lại khi cần, gửi, báo kết quả, và hộp xem tệp. Cả trang chỉ có một hộp thoại và
 * mỗi lúc một thao tác ghi. Không tự gửi lại.
 */
export function useReview({ restaurant, noticeRef, headingRef }: ReviewOptions) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<PageNotice | null>(null)
  const opener = useRef<HTMLElement | null>(null)
  const focusNotice = useFocusAfterUnlock(() => noticeRef.current?.focus())
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  const [sending, setSending] = useState<ReviewTask | null>(null)
  // `task`, `file` giữ lại sau khi đóng để chữ không mất lúc hộp mờ dần.
  const [dialog, setDialog] = useState<"confirm" | "file" | null>(null)
  const [task, setTask] = useState<ReviewTask | null>(null)
  const [file, setFile] = useState<ViewedFile | null>(null)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  /** Lần gửi không qua hộp thoại mà chưa rõ kết quả. */
  const [unclear, setUnclear] = useState<ReviewTask | null>(null)
  /** Giấy máy chủ đã nhận xử lý: tải lại chưa được thì cũng không cho bấm nữa. */
  const [handled, setHandled] = useState<ReadonlySet<number>>(new Set())

  /** Số lần thấy việc đã xong nhờ tải lại hồ sơ: hàng chờ khi đó cũng đã cũ. */
  const [foundOut, setFoundOut] = useState(0)

  const asked = dialog === "confirm" ? task : unclear
  const { data: watched } = useAdminRestaurant(!restaurant && dialog === "confirm" && task ? task.restaurantId : null)
  const latest = restaurant ?? watched

  const refetch = (queryKey: readonly unknown[]) => queryClient.refetchQueries({ queryKey, type: "active" })
  const refetchQueues = () => refetch(adminQueuesKey(userId))
  const cancelReads = () => queryClient.cancelQueries({ queryKey: adminRestaurantsKey(userId) })

  function clearMessages() {
    setNotice(null)
    setDialogError(undefined)
    setUnclear(null)
  }

  /** Đóng hộp hỏi lại và báo ở đầu trang. Hộp xem tệp có thể đang mở trong lúc gửi: không đụng tới. */
  function conclude(about: ReviewTask, tone: PageNotice["tone"], text: string) {
    setDialog((current) => (current === "confirm" ? null : current))
    setUnclear(null)
    setNotice({ tone, text, subject: restaurant ? undefined : about.restaurantName })
  }

  // Dữ liệu tải lại cho thấy việc đang hỏi đã xong hoặc đã đổi ở nơi khác (điều chỉnh state khi render). Đang gửi thì chờ kết
  // quả của lần gửi đó.
  const state = asked && latest && !sending ? taskState(asked, latest, userId) : "open"
  if (asked && state !== "open") {
    if (state === "done") conclude(asked, "success", doneText(asked))
    else conclude(asked, "error", ADMIN_ALREADY_PROCESSED)
    setFoundOut((count) => count + 1)
  }
  const onFoundOut = useEffectEvent(() => void refetchQueues())
  useEffect(() => {
    if (foundOut > 0) onFoundOut()
  }, [foundOut])

  /** Duyệt, từ chối hồ sơ trả về hồ sơ mới; duyệt, từ chối giấy thì không. */
  async function send(current: ReviewTask, reason: string): Promise<RestaurantView | void> {
    const { restaurantId } = current
    switch (current.kind) {
      case "approve-document":
        return approveDocument(restaurantId, current.document.id)
      case "reject-document":
        return rejectDocument(restaurantId, current.document.id, reason)
      case "approve-profile":
        return approveRestaurant(restaurantId)
      case "reject-profile":
        return rejectRestaurant(restaurantId, reason)
    }
  }

  async function onSent(current: ReviewTask, updated: RestaurantView | void) {
    if (updated) queryClient.setQueryData(adminRestaurantKey(userId, current.restaurantId), updated)
    if ("document" in current) {
      const { id } = current.document
      setHandled((ids) => new Set(ids).add(id))
      // Máy chủ đã nhận: bỏ khỏi hàng chờ ngay, để số đếm và danh sách cùng giảm mà không chờ lượt tải lại.
      queryClient.setQueriesData<Page<PendingDocumentsItem>>(
        { queryKey: adminQueueKey(userId, "documents") },
        (page) => page && withoutDocument(page, current.restaurantId, id)
      )
      // Phản hồi là giấy, không phải hồ sơ; giấy cũ cùng loại cũng vừa đổi nên phải đọc lại cả hồ sơ.
      if (restaurant) await refetch(adminRestaurantKey(userId, restaurant.id))
    }
    void refetchQueues()
  }

  async function onRefused(current: ReviewTask, error: ApiError) {
    const text = commerceErrorMessage(error, "adminRestaurant")
    if (isTransient(error)) {
      // Không rõ máy chủ đã nhận chưa: báo ngay, tải lại phía sau; phần điều chỉnh ở trên đóng hộp nếu việc đã xong.
      void refetch(adminRestaurantsKey(userId))
      return () => {
        if (dialog === "confirm") {
          setDialogError(text)
          return
        }
        setUnclear(current)
        setNotice({ tone: "error", text })
      }
    }
    if (error.code === "VALIDATION_ERROR" && dialog === "confirm") return () => setDialogError(text)

    await refetch(adminRestaurantsKey(userId))
    const cached = queryClient.getQueryState<RestaurantView>(adminRestaurantKey(userId, current.restaurantId))
    // Lần gửi trước mất phản hồi nhưng máy chủ đã lưu: việc này chính mình vừa làm xong.
    const mine = error.code === "ALREADY_PROCESSED" && cached?.status === "success" && cached.data && taskState(current, cached.data, userId) === "done"
    return () => (mine ? conclude(current, "success", doneText(current)) : conclude(current, "error", text))
  }

  async function perform(current: ReviewTask, reason = "") {
    if (busy.current) return
    busy.current = true
    clearMessages()
    setSending(current)
    let settle = () => conclude(current, "success", doneText(current))
    // Lượt đọc bắt đầu trước khi máy chủ lưu mà về muộn sẽ ghi đè trạng thái mới; nhịp hỏi có thể chen vào lúc đang gửi.
    await cancelReads()
    try {
      const updated = await send(current, reason)
      await cancelReads()
      await onSent(current, updated)
    } catch (raw) {
      settle = await onRefused(current, normalizeAxiosError(raw))
    }
    await cacheDelivered()
    busy.current = false
    setSending(null)
    settle()
    // Không qua hộp thoại thì nút vừa bấm đã mất hoặc vừa bị khóa, con trỏ rơi về đầu trang.
    if (dialog !== "confirm") focusNotice()
  }

  return {
    notice,
    closeNotice: () => setNotice(null),
    /** Việc đang gửi. */
    sending,
    handled,

    /** Bắt đầu một quyết định; hỏi lại khi không còn đường lui. */
    start(next: ReviewTask, profile: ApprovalStatus, button: HTMLElement) {
      if (busy.current) return
      if (!needsConfirm(next.kind, profile)) {
        void perform(next)
        return
      }
      clearMessages()
      opener.current = button
      setTask(next)
      setDialog("confirm")
    },
    view(next: ViewedFile, button: HTMLElement) {
      if (dialog === "confirm") return
      setNotice(null)
      opener.current = button
      setFile(next)
      setDialog("file")
    },

    dialog,
    task,
    file,
    dialogError,
    confirm(reason?: string) {
      // Nút còn bấm được lúc hộp thoại đang mờ dần: đã đóng thì không gửi nữa.
      if (dialog === "confirm" && task) void perform(task, reason)
    },
    closeDialog: () => setDialog(null),
    /** Hộp thoại đã đóng: con trỏ tới câu báo, không có thì về nút vừa bấm; nút đã mất thì về tiêu đề trang. */
    restoreFocus(event: Event) {
      event.preventDefault()
      const button = opener.current?.isConnected ? opener.current : null
      const target = noticeRef.current ?? button ?? headingRef.current
      target?.focus()
    },
  }
}

export type Review = ReturnType<typeof useReview>
