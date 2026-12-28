import type { AdminSession } from "@/features/admin-flash-sale/api/types"
import type { ReviewTask } from "@/features/admin-flash-sale/sessionRules"
import type { DecisionText } from "@/features/admin-shared/components/DecisionDialog"
import type { SessionStatus } from "@/features/merchant-flash-sale/api/types"
import { formatInteger, formatMoney } from "@/lib/format"

/** Chủ quán vẫn thấy món đã đăng ký kèm dòng "Phiên đã hủy nên món không được bán.", nên không nói quán không thấy gì. */
export function describeCancel({ name }: Pick<AdminSession, "name">): DecisionText {
  return {
    title: `Hủy phiên ${name}?`,
    description: "Khách không thấy phiên này nữa và quán không đăng ký thêm được. Các món đã đăng ký không được bán. Không thể hoàn tác.",
    confirmLabel: "Hủy phiên",
  }
}

export function describeReview({ kind, item }: ReviewTask): DecisionText {
  const { dishName, restaurantName, salePrice, totalQuantity, maxPerCustomer } = item
  if (kind === "reject") {
    return {
      title: `Từ chối ${dishName}?`,
      description: "Chủ quán thấy lý do này. Món này không đăng ký lại vào phiên này được.",
      confirmLabel: "Từ chối",
    }
  }
  return {
    title: `Duyệt ${dishName} vào phiên?`,
    description: `${restaurantName} bán ${formatMoney(salePrice)}, ${formatInteger(totalQuantity)} suất, tối đa ${maxPerCustomer} mỗi khách. Duyệt rồi không gỡ khỏi phiên được.`,
    confirmLabel: "Duyệt",
  }
}

export function reviewDoneText({ kind, item }: ReviewTask): string {
  return kind === "approve" ? `Đã duyệt ${item.dishName} vào phiên.` : `Đã từ chối ${item.dishName}.`
}

/** Câu dưới tên phiên ở trang duyệt đăng ký. */
export function sessionHint(status: SessionStatus): string {
  return status === "SCHEDULED" ? "Chỉ duyệt được trước khi phiên mở." : "Phiên này không còn duyệt đăng ký được."
}
