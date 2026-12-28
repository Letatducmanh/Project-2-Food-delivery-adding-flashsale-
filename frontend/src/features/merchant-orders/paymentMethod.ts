import type { PaymentMethod } from "@/features/orders/api/types"
import { PAYMENT_METHOD_LABELS } from "@/lib/status"

/** Tên ngắn cho thẻ đơn: "COD" hoặc "VNPay". */
export function shortPaymentMethod(method: PaymentMethod): string {
  return method === "COD" ? "COD" : (PAYMENT_METHOD_LABELS[method] ?? method)
}
