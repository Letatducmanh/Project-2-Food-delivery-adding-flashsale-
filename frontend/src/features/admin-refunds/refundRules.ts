import type { PageNotice } from "@/components/NoticeAlert"
import type { RefundStatus, RefundView } from "@/features/admin-refunds/api/types"
import type { DecisionText } from "@/features/admin-shared/components/DecisionDialog"
import { withRow } from "@/features/admin-shared/pageRows"
import type { Page } from "@/features/restaurants/api/types"
import { formatMoney } from "@/lib/format"
import { REFUND_REASON_LABELS } from "@/lib/status"

/** Mã lạ thì hiện nguyên mã. */
export function refundReasonLabel(reason: string): string {
  return Object.hasOwn(REFUND_REASON_LABELS, reason) ? REFUND_REASON_LABELS[reason] : reason
}

export function describeRetry({ orderCode, amount }: RefundView): DecisionText {
  return {
    title: `Hoàn ${formatMoney(amount)} cho đơn ${orderCode}?`,
    description: "Hệ thống gọi cổng thanh toán một lần để hoàn tiền cho khách.",
    confirmLabel: "Chạy lại",
  }
}

/** Câu báo sau khi chạy lại. Máy chủ trả `200` cả khi cổng vẫn từ chối: chỉ `status` trong thân mới nói lên kết quả. */
export function refundOutcome({ status, orderCode, amount, lastError }: RefundView): Pick<PageNotice, "tone" | "text"> {
  switch (status) {
    case "SUCCESS":
      return { tone: "success", text: `Đã hoàn ${formatMoney(amount)} cho đơn ${orderCode}.` }
    case "FAILED":
      return { tone: "error", text: `Cổng thanh toán vẫn chưa hoàn được đơn ${orderCode}.${lastError ? ` Lỗi: ${lastError}.` : ""}` }
    case "PENDING":
      return { tone: "success", text: `Đơn ${orderCode} đang được hoàn tiền.` }
  }
}

/** Danh sách (đang lọc theo `status`) sau khi một lệnh chạy lại. */
export function withRefund(page: Page<RefundView>, status: RefundStatus, updated: RefundView): Page<RefundView> {
  return withRow(page, updated, (row) => row.refundId === updated.refundId, status === updated.status)
}

const EMPTY: Record<RefundStatus, string> = {
  FAILED: "Không có lệnh nào chưa hoàn được",
  PENDING: "Không có lệnh nào đang hoàn tiền",
  SUCCESS: "Chưa có lệnh nào đã hoàn tiền",
}

export function emptyRefundsText(status: RefundStatus): string {
  return EMPTY[status]
}
