import type { AdminRegistration, AdminSession, SessionDraft } from "@/features/admin-flash-sale/api/types"
import type { TaskState } from "@/features/admin-shared/hooks/useDecision"
import { withRow } from "@/features/admin-shared/pageRows"
import type { RegistrationStatus, SessionStatus } from "@/features/merchant-flash-sale/api/types"
import type { Page } from "@/features/restaurants/api/types"

// Quản trị viên được làm gì theo trạng thái phiên và đăng ký, như máy chủ (SessionService, ItemReviewService).

/** Hủy đúng phiên đang hiện, kèm số phiên bản của nó. */
export interface CancelTask {
  session: AdminSession
}

export interface ReviewTask {
  kind: "approve" | "reject"
  item: AdminRegistration
}

const RESULT = { approve: "APPROVED", reject: "REJECTED" } as const

export function isEditable(status: SessionStatus): boolean {
  return status === "SCHEDULED"
}

export function canReview(status: RegistrationStatus, session: SessionStatus): boolean {
  return status === "PENDING" && isEditable(session)
}

/** Phiên chỉ đi tới, không quay lại. */
const PROGRESS: Record<SessionStatus, number> = { SCHEDULED: 0, ACTIVE: 1, ENDED: 2, CANCELLED: 2 }

/** Trạng thái mới nhất trong hai nguồn được đọc ở hai lúc khác nhau. */
export function latestSessionStatus(session: SessionStatus, item: SessionStatus | undefined): SessionStatus {
  return item !== undefined && PROGRESS[item] > PROGRESS[session] ? item : session
}

const sameTime = (a: string, b: string) => new Date(a).getTime() === new Date(b).getTime()

/** Trùng cả tên, giờ bắt đầu và giờ kết thúc. */
export function isSameSession(session: SessionDraft, draft: SessionDraft): boolean {
  return session.name === draft.name.trim() && sameTime(session.startAt, draft.startAt) && sameTime(session.endAt, draft.endAt)
}

/** Lần sửa mất phản hồi mà máy chủ đã lưu. */
export function isEditSaved(before: AdminSession, latest: AdminSession, draft: SessionDraft): boolean {
  return latest.version > before.version && isSameSession(latest, draft)
}

/**
 * Hộp tạo (`session` null) hoặc sửa phiên khi có dữ liệu mới. `saved`: lần gửi chưa rõ kết quả (`sent`) đã xong. `closed`: phiên
 * đang sửa không còn sắp diễn ra.
 */
export function editorState(session: AdminSession | null, sent: SessionDraft | null, sessions: AdminSession[]): "open" | "saved" | "closed" {
  if (!session) return sent && sessions.some((row) => isEditable(row.status) && isSameSession(row, sent)) ? "saved" : "open"
  const latest = sessions.find((row) => row.id === session.id)
  if (latest && sent && isEditSaved(session, latest, sent)) return "saved"
  return latest && isEditable(latest.status) ? "open" : "closed"
}

/** Phiên không ghi ai hủy: trùng lý do vừa gửi là việc chính mình vừa làm. */
export function cancelTaskState({ session }: CancelTask, sessions: AdminSession[], sentReason: string | undefined): TaskState {
  const latest = sessions.find((row) => row.id === session.id)
  if (!latest) return "changed"
  if (isEditable(latest.status)) return "open"
  return latest.status === "CANCELLED" && sentReason !== undefined && latest.cancelReason === sentReason ? "done" : "changed"
}

export function reviewTaskState({ kind, item }: ReviewTask, items: AdminRegistration[], adminId: number | null): TaskState {
  const latest = items.find((row) => row.id === item.id)
  if (!latest) return "changed"
  if (latest.status === RESULT[kind] && latest.reviewedBy === adminId) return "done"
  return canReview(latest.status, latest.sessionStatus) ? "open" : "changed"
}

/** Danh sách phiên (đang lọc theo `status`) sau khi một phiên đổi. */
export function withSession(page: Page<AdminSession>, status: SessionStatus | null, updated: AdminSession): Page<AdminSession> {
  return withRow(page, updated, (row) => row.id === updated.id, status === null || status === updated.status)
}

/** Danh sách đăng ký (đang lọc theo `status`) sau khi một đăng ký được xử lý. */
export function withItem(page: Page<AdminRegistration>, status: RegistrationStatus | null, updated: AdminRegistration): Page<AdminRegistration> {
  return withRow(page, updated, (row) => row.id === updated.id, status === null || status === updated.status)
}
