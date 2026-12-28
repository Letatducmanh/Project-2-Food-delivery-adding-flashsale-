import type { ReviewTask } from "@/features/admin-restaurants/reviewRules"
import { DOCUMENT_LABELS } from "@/features/merchant-restaurant/profileRules"

/** Chữ của hộp thoại hỏi lại. */
export function describeTask(task: ReviewTask): { title: string; description: string; confirmLabel: string } {
  switch (task.kind) {
    case "approve-profile":
      return {
        title: `Duyệt hồ sơ ${task.restaurantName}?`,
        description: "Khách sẽ thấy quán này. Quán nhận đơn được sau khi chủ quán bật nhận đơn. Không thể hoàn tác.",
        confirmLabel: "Duyệt hồ sơ",
      }
    case "reject-profile":
      return {
        title: `Từ chối hồ sơ ${task.restaurantName}?`,
        description: "Chủ quán thấy lý do này, sửa hồ sơ rồi gửi duyệt lại.",
        confirmLabel: "Từ chối hồ sơ",
      }
    case "reject-document":
      return {
        title: "Từ chối giấy này?",
        description: `${DOCUMENT_LABELS[task.document.docType]}: ${task.document.fileName}. Chủ quán thấy lý do này.`,
        confirmLabel: "Từ chối giấy",
      }
    case "approve-document":
      return {
        title: "Duyệt giấy mới?",
        description: `${DOCUMENT_LABELS[task.document.docType]}: ${task.document.fileName}. Giấy cũ cùng loại hết hiệu lực ngay. Không thể hoàn tác.`,
        confirmLabel: "Duyệt giấy",
      }
  }
}

/** Câu báo xong việc. */
export function doneText(task: ReviewTask): string {
  const verb = task.kind === "approve-document" || task.kind === "approve-profile" ? "Đã duyệt" : "Đã từ chối"
  return "document" in task
    ? `${verb} ${DOCUMENT_LABELS[task.document.docType].toLowerCase()}.`
    : `${verb} hồ sơ ${task.restaurantName}.`
}
