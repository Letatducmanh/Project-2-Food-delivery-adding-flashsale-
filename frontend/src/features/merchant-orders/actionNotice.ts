import { commerceErrorMessage } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"

export interface ActionNotice {
  tone: "info" | "error"
  text: string
}

/** Đơn đã sang trạng thái khác (tự hủy, khách hủy, tab khác vừa bấm): thông tin, không phải lỗi của người bấm. */
export function isOrderMoved(error: ApiError): boolean {
  return error.code === "INVALID_STATUS_TRANSITION"
}

export function actionNotice(error: ApiError): ActionNotice {
  return { tone: isOrderMoved(error) ? "info" : "error", text: commerceErrorMessage(error, "merchantOrder") }
}
