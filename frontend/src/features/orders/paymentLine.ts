import { getStatusInfo, PAYMENT_METHOD_LABELS } from "@/lib/status"

/**
 * Dòng thanh toán ở chi tiết đơn (data-model.md, `orderPayment`). COD chỉ hiện phương thức: tiền thu khi giao nên
 * "Chưa thanh toán" gây hiểu nhầm (kể cả đơn đã hoàn tất). Phương thức khác: "{phương thức} · {nhãn orderPayment}".
 */
export function paymentLine(paymentMethod: string, paymentStatus: string): string {
  const method = PAYMENT_METHOD_LABELS[paymentMethod] ?? paymentMethod
  if (paymentMethod === "COD") return method
  return `${method} · ${getStatusInfo("orderPayment", paymentStatus).label}`
}
