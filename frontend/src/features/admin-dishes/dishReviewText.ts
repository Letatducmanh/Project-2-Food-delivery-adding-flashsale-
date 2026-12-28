import type { AdminDishView, DishRequestType } from "@/features/admin-dishes/api/types"
import type { DishTask } from "@/features/admin-dishes/dishReviewRules"
import { formatDateTime } from "@/lib/format"

export const REQUEST_LABELS: Record<DishRequestType, string> = { NEW: "Món mới", RESUBMISSION: "Gửi lại" }

/** Chữ của hộp thoại hỏi lại. Duyệt món thì không hỏi. */
export function describeDishTask({ kind, name }: Pick<DishTask, "kind" | "name">): { title: string; description: string; confirmLabel: string } {
  if (kind === "remove") {
    return {
      title: `Gỡ món ${name}?`,
      description:
        "Khách không thấy món này nữa. Chủ quán không sửa hay gửi lại được, phải tạo món mới. Đăng ký Flash Sale của món không tự hủy. Không thể hoàn tác.",
      confirmLabel: "Gỡ món",
    }
  }
  return {
    title: `Từ chối món ${name}?`,
    description: "Chủ quán thấy lý do này, sửa món rồi gửi duyệt lại.",
    confirmLabel: "Từ chối món",
  }
}

const DONE_VERBS = { approve: "Đã duyệt", reject: "Đã từ chối", remove: "Đã gỡ" } as const

/** Câu báo xong việc. */
export function dishDoneText({ kind, name }: Pick<DishTask, "kind" | "name">): string {
  return `${DONE_VERBS[kind]} món ${name}.`
}

export interface DecisionLines {
  text: string
  reason?: string
  next?: string
}

/** Chữ của thẻ quyết định. Lý do chỉ có ở món bị từ chối hoặc đã gỡ. */
export function dishDecisionLines({ approvalStatus, reviewedAt, reviewNote }: AdminDishView): DecisionLines {
  const at = reviewedAt ? ` lúc ${formatDateTime(reviewedAt)}` : ""
  switch (approvalStatus) {
    case "PENDING":
      return { text: "Duyệt xong khách nhìn thấy món ngay." }
    case "APPROVED":
      return { text: `Đã duyệt${at}.` }
    case "REJECTED":
      return { text: `Đã từ chối${at}.`, reason: reviewNote ?? undefined, next: "Chờ chủ quán sửa và gửi lại." }
    case "REMOVED":
      return { text: `Đã gỡ${at}.`, reason: reviewNote ?? undefined }
  }
}
