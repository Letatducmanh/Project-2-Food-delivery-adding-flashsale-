import { useQueryClient } from "@tanstack/react-query"
import { useEffect, useEffectEvent, useRef, useState, type RefObject } from "react"
import type { PageNotice } from "@/components/NoticeAlert"
import { useFocusAfterUnlock } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import { ADMIN_ALREADY_PROCESSED, commerceErrorMessage, type CommerceContext } from "@/lib/commerceErrors"
import { isTransient, normalizeAxiosError, type ApiError } from "@/lib/errors"
import { cacheDelivered } from "@/lib/queryClient"

/** `open`: còn làm được. `done`: chính quản trị viên này đã làm xong. `changed`: đã đổi theo cách khác. */
export type TaskState = "open" | "done" | "changed"

/** Phần riêng của từng loại việc. `T`: việc cần quyết định. `V`: dữ liệu chi tiết. `R`: phản hồi khi gửi. */
export interface DecisionRules<T, V, R> {
  errorContext: CommerceContext
  /** Tiền tố của mọi truy vấn trong khu này. */
  rootKey: readonly unknown[]
  /** Tiền tố của các danh sách, tải lại sau mỗi việc xong. */
  listsKey: readonly unknown[]
  detailKey: (task: T) => readonly unknown[]
  /** Hook đọc dữ liệu mới nhất. `watching`: việc đang hỏi trong hộp thoại, để trang danh sách biết cần theo dõi cái nào. */
  useLatest: (watching: T | null) => V | undefined
  /** `sentReason`: lý do của lần gửi gần nhất cho việc này, `undefined` khi chưa gửi. */
  taskState: (task: T, latest: V, sentReason: string | undefined) => TaskState
  doneText: (task: T) => string
  /** Câu báo khi dữ liệu tải lại cho thấy việc đã đổi ở nơi khác; mặc định là câu chung. */
  changedText?: (task: T, latest: V) => string
  /** Câu báo đọc từ phản hồi, khi máy chủ trả `200` cả lúc việc chưa xong; mặc định là `doneText`. */
  outcome?: (task: T, result: R) => Pick<PageNotice, "tone" | "text">
  /** Mã lỗi có thể do chính lần gửi trước đã xong mà mất phản hồi; mặc định chỉ `ALREADY_PROCESSED`. */
  processedCodes?: readonly string[]
  /** Việc trên bản vừa tải lại. Có thì `VERSION_CONFLICT` giữ hộp, và lần bấm sau gửi theo bản mới. */
  renew?: (task: T, latest: V) => T
  /** Chưa rõ kết quả thì đóng hộp và báo ở đầu trang, để người dùng xem lại danh sách trước khi bấm nữa. */
  closeWhenUnclear?: boolean
  /** Tên đứng đầu câu báo, khi trang có nhiều đối tượng. */
  subject?: (task: T, tone: PageNotice["tone"]) => string | undefined
  send: (task: T, reason: string) => Promise<R>
  /** Máy chủ đã nhận: ghi kết quả vào bản đệm. Danh sách được tải lại ngay sau đó. */
  onSent: (task: T, result: R) => Promise<void> | void
}

export interface DecisionRefs {
  /** Câu báo ở đầu trang, nhận con trỏ sau mỗi thao tác. */
  noticeRef: RefObject<HTMLElement | null>
  /** Tiêu đề trang, nhận con trỏ khi nút vừa bấm không còn. */
  headingRef: RefObject<HTMLElement | null>
}

const PROCESSED = ["ALREADY_PROCESSED"]

/**
 * Khuôn chung của mọi quyết định trên một trang quản trị: hỏi lại khi cần, gửi, báo kết quả. Cả trang chỉ có một hộp thoại và
 * mỗi lúc một thao tác ghi. Không tự gửi lại.
 */
export function useDecision<T extends object, V, R>(rules: DecisionRules<T, V, R>, { noticeRef, headingRef }: DecisionRefs) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<PageNotice | null>(null)
  const opener = useRef<HTMLElement | null>(null)
  const focusNotice = useFocusAfterUnlock(() => noticeRef.current?.focus())
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  const [sending, setSending] = useState<T | null>(null)
  /** `viewer`: hộp của trang gọi. */
  const [dialog, setDialog] = useState<"confirm" | "viewer" | null>(null)
  // Giữ lại sau khi đóng để chữ không mất lúc hộp mờ dần.
  const [task, setTask] = useState<T | null>(null)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  /** Lần gửi không qua hộp thoại mà chưa rõ kết quả. */
  const [unclear, setUnclear] = useState<T | null>(null)
  const [sentReason, setSentReason] = useState<string | undefined>(undefined)
  /** Số lần kết luận mà không qua lần gửi ở đây (tải lại thấy đã xong, hộp của trang gọi báo xong): danh sách đã cũ. */
  const [foundOut, setFoundOut] = useState(0)

  const watching = dialog === "confirm" ? task : null
  const asked = watching ?? unclear
  const latest = rules.useLatest(watching)

  const refetch = (queryKey: readonly unknown[]) => queryClient.refetchQueries({ queryKey, type: "active" })
  const cancelReads = () => queryClient.cancelQueries({ queryKey: rules.rootKey })

  function clearMessages() {
    setNotice(null)
    setDialogError(undefined)
    setUnclear(null)
  }

  /** Đóng hộp hỏi lại và báo ở đầu trang. Hộp xem có thể đang mở trong lúc gửi: không đụng tới. */
  function conclude(about: T, tone: PageNotice["tone"], text: string) {
    setDialog((current) => (current === "confirm" ? null : current))
    setUnclear(null)
    setNotice({ tone, text, subject: rules.subject?.(about, tone) })
  }

  // Dữ liệu tải lại cho thấy việc đang hỏi đã xong hoặc đã đổi ở nơi khác (điều chỉnh state khi render). Đang gửi thì chờ kết
  // quả của lần gửi đó.
  const state = asked && latest && !sending ? rules.taskState(asked, latest, sentReason) : "open"
  if (asked && latest && state !== "open") {
    if (state === "done") conclude(asked, "success", rules.doneText(asked))
    else conclude(asked, "error", rules.changedText?.(asked, latest) ?? ADMIN_ALREADY_PROCESSED)
    setFoundOut((count) => count + 1)
  }
  const onFoundOut = useEffectEvent(() => void refetch(rules.listsKey))
  useEffect(() => {
    if (foundOut > 0) onFoundOut()
  }, [foundOut])

  async function onRefused(current: T, reason: string, error: ApiError) {
    const text = commerceErrorMessage(error, rules.errorContext)
    if (isTransient(error)) {
      // Không rõ máy chủ đã nhận chưa: báo ngay, tải lại phía sau; phần điều chỉnh ở trên đóng hộp nếu việc đã xong.
      void refetch(rules.rootKey)
      if (rules.closeWhenUnclear) return () => conclude(current, "error", text)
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

    await refetch(rules.rootKey)
    const cached = queryClient.getQueryState<V>(rules.detailKey(current))
    const fresh = cached?.status === "success" ? cached.data : undefined
    if (error.code === "VERSION_CONFLICT" && rules.renew && dialog === "confirm") {
      const next = fresh ? rules.renew(current, fresh) : current
      return () => {
        setTask(next)
        setDialogError(text)
      }
    }
    // Lần gửi trước mất phản hồi nhưng máy chủ đã lưu: việc này chính mình vừa làm xong.
    const processed = error.code !== undefined && (rules.processedCodes ?? PROCESSED).includes(error.code)
    const mine = processed && fresh && rules.taskState(current, fresh, reason) === "done"
    return () => (mine ? conclude(current, "success", rules.doneText(current)) : conclude(current, "error", text))
  }

  async function perform(current: T, reason = "") {
    if (busy.current) return
    busy.current = true
    clearMessages()
    setSentReason(reason)
    setSending(current)
    let settle = () => conclude(current, "success", rules.doneText(current))
    // Lượt đọc bắt đầu trước khi máy chủ lưu mà về muộn sẽ ghi đè trạng thái mới; nhịp hỏi có thể chen vào lúc đang gửi.
    await cancelReads()
    try {
      const result = await rules.send(current, reason)
      await cancelReads()
      await rules.onSent(current, result)
      const outcome = rules.outcome?.(current, result)
      // Câu của `outcome` đã tự nói rõ về cái nào.
      if (outcome) {
        settle = () => {
          conclude(current, outcome.tone, outcome.text)
          setNotice(outcome)
        }
      }
      void refetch(rules.listsKey)
    } catch (raw) {
      settle = await onRefused(current, reason, normalizeAxiosError(raw))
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

    /** Bắt đầu một quyết định. `ask`: hỏi lại bằng hộp thoại trước khi gửi. */
    start(next: T, ask: boolean, button: HTMLElement) {
      if (busy.current) return
      if (!ask) {
        void perform(next)
        return
      }
      clearMessages()
      opener.current = button
      setSentReason(undefined)
      setTask(next)
      setDialog("confirm")
    },
    /** Mở hộp của trang gọi (xem tệp, biểu mẫu); trả `false` khi hộp hỏi lại đang mở. */
    openViewer(button: HTMLElement): boolean {
      if (dialog === "confirm") return false
      setNotice(null)
      opener.current = button
      setDialog("viewer")
      return true
    },
    /** Kết quả của hộp do trang gọi tự gửi: đóng hộp, báo ở đầu trang, tải lại danh sách. */
    report(result: PageNotice) {
      setDialog(null)
      setNotice(result)
      setFoundOut((count) => count + 1)
    },

    dialog,
    task,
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

export type Decision<T extends object> = ReturnType<typeof useDecision<T, unknown, unknown>>
