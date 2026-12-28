import { useQueryClient } from "@tanstack/react-query"
import { useRef, useState } from "react"
import { createSession, updateSession } from "@/features/admin-flash-sale/api/adminFlashSaleApi"
import type { AdminSession, SessionDraft } from "@/features/admin-flash-sale/api/types"
import { adminFlashSaleKey, allSessionsKey, useAllSessions } from "@/features/admin-flash-sale/hooks/useAdminFlashSale"
import { replaceSession, type SessionCancel } from "@/features/admin-flash-sale/hooks/useSessionCancel"
import { editorState, isSameSession } from "@/features/admin-flash-sale/sessionRules"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import { commerceErrorMessage, overlapDetailsSchema, readDetails, SESSION_NOT_SCHEDULED_TEXT } from "@/lib/commerceErrors"
import { isTransient, normalizeAxiosError, type ApiError } from "@/lib/errors"
import { cacheDelivered } from "@/lib/queryClient"

/** Phần của `useDecision` mà hộp biểu mẫu cần: hộp thoại và câu báo dùng chung với hộp hủy phiên. */
export type EditorHost = Pick<SessionCancel, "dialog" | "openViewer" | "closeDialog" | "report" | "restoreFocus">

/**
 * Tạo và sửa phiên. Gửi một lần mỗi lần bấm, không tự gửi lại. Nội dung đang nhập do biểu mẫu giữ; ở đây chỉ giữ bản phiên mà
 * biểu mẫu so sánh và lần gửi chưa rõ kết quả.
 */
export function useSessionEditor(host: EditorHost) {
  const { userId } = useAdmin()
  const queryClient = useQueryClient()
  const open = host.dialog === "viewer"
  /** Mỗi lần mở là một biểu mẫu mới. */
  const [formId, setFormId] = useState(0)
  /** Phiên đang sửa, bản mới nhất đã tải; `null` khi tạo phiên. */
  const [session, setSession] = useState<AdminSession | null>(null)
  const [unclear, setUnclear] = useState<SessionDraft | null>(null)
  const [pending, setPending] = useState(false)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  const { data: sessions } = useAllSessions(open && (session !== null || unclear !== null))

  const refetch = () => queryClient.refetchQueries({ queryKey: adminFlashSaleKey(userId), type: "active" })
  const cancelReads = () => queryClient.cancelQueries({ queryKey: adminFlashSaleKey(userId) })
  const saved = (name: string) => host.report({ tone: "success", text: `${session ? "Đã lưu" : "Đã tạo"} phiên ${name}.` })
  const blocked = (text: string) => host.report({ tone: "error", text, subject: session?.name })

  // Dữ liệu tải lại cho thấy lần gửi chưa rõ kết quả đã xong, hoặc phiên đang sửa vừa mở (điều chỉnh state khi render).
  const state = open && !pending && sessions ? editorState(session, unclear, sessions) : "open"
  if (state !== "open") {
    setUnclear(null)
    if (state === "saved") saved((unclear ?? session)?.name ?? "")
    else blocked(SESSION_NOT_SCHEDULED_TEXT)
  }

  /** Việc cần làm sau khi mở khóa, và lỗi để biểu mẫu hiện (nếu hộp còn mở). */
  async function onRefused(draft: SessionDraft, error: ApiError): Promise<{ settle?: () => void; error?: ApiError }> {
    if (isTransient(error)) {
      // Không rõ máy chủ đã nhận chưa: tải lại phía sau, phần điều chỉnh ở trên đóng hộp nếu đã xong.
      void refetch()
      return { settle: () => setUnclear(draft), error }
    }
    if (error.code === "SESSION_OVERLAP") {
      // Bấm lại sau lần mất phản hồi: phiên bị chồng chính là phiên vừa tạo.
      const other = readDetails(error, overlapDetailsSchema)?.overlapping
      const mine = !session && unclear !== null && other !== undefined && isSameSession(other, draft)
      return mine ? { settle: () => saved(draft.name) } : { error }
    }
    const moved = error.code === "SESSION_NOT_SCHEDULED" || error.code === "SESSION_NOT_FOUND"
    if (!moved && error.code !== "VERSION_CONFLICT") return { error }

    await refetch()
    const cached = queryClient.getQueryState<AdminSession[]>(allSessionsKey(userId, true))
    const fresh = cached?.status === "success" ? cached.data : undefined
    if (unclear && fresh && editorState(session, draft, fresh) === "saved") return { settle: () => saved(draft.name) }
    if (moved) return { settle: () => blocked(commerceErrorMessage(error, "adminFlashSale")) }
    const latest = fresh?.find((row) => row.id === session?.id)
    return {
      settle: () => {
        setUnclear(null)
        if (latest) setSession(latest)
      },
      error,
    }
  }

  return {
    open,
    formId,
    session,
    pending,
    create(button: HTMLElement) {
      start(null, button)
    },
    edit(target: AdminSession, button: HTMLElement) {
      start(target, button)
    },
    close() {
      if (!pending) host.closeDialog()
    },
    restoreFocus: host.restoreFocus,
    /** Trả lỗi để biểu mẫu hiện; `null` khi hộp đã đóng kèm câu báo. */
    async submit(draft: SessionDraft): Promise<ApiError | null> {
      // Nút còn bấm được lúc hộp thoại đang mờ dần: đã đóng thì không gửi nữa.
      if (busy.current || !open) return null
      busy.current = true
      setPending(true)
      let settle: (() => void) | undefined = () => saved(draft.name)
      let shown: ApiError | undefined
      // Lượt đọc bắt đầu trước khi máy chủ lưu mà về muộn sẽ ghi đè trạng thái mới.
      await cancelReads()
      try {
        const updated = session ? await updateSession(session.id, { ...draft, version: session.version }) : await createSession(draft)
        await cancelReads()
        replaceSession(queryClient, userId, updated)
      } catch (raw) {
        const refused = await onRefused(draft, normalizeAxiosError(raw))
        settle = refused.settle
        shown = refused.error
      }
      await cacheDelivered()
      busy.current = false
      setPending(false)
      settle?.()
      return shown ?? null
    },
  }

  function start(target: AdminSession | null, button: HTMLElement) {
    if (!host.openViewer(button)) return
    setFormId((id) => id + 1)
    setSession(target)
    setUnclear(null)
  }
}

export type SessionEditor = ReturnType<typeof useSessionEditor>
