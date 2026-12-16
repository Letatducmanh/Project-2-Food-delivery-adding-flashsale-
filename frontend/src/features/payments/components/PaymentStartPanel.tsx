import { useQueryClient } from "@tanstack/react-query"
import { Loader2 } from "lucide-react"
import { useEffect, useRef } from "react"
import { Link } from "react-router"
import { Button } from "@/components/ui/button"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { useStartPayment } from "@/features/payments/hooks/useStartPayment"
import { orderQueryKey } from "@/features/orders/hooks/orderKeys"
import { commerceErrorMessage } from "@/lib/commerceErrors"

export interface PaymentStartPanelProps {
  orderId: number
}

const TIMED_OUT_MESSAGE = "Đơn đã được tạo nhưng chưa lấy được liên kết thanh toán. Bấm Thử lại sau vài giây."

/**
 * Bảng hiện sau khi đặt đơn VNPAY (specs/012-giao-dien-thanh-toan, FR-503, FR-504, D172).
 * Tự lấy liên kết thanh toán một lần (chốt `useRef` để StrictMode không gửi hai lần) rồi chuyển cả trang sang cổng.
 * "Thử lại" chỉ gọi lại `payment-link` với cùng mã đơn, không bao giờ đặt đơn mới. Mã đơn lấy từ bộ nhớ đệm
 * (`["order", userId, id]`, do `usePlaceOrder` ghi); không có thì bỏ mã, không thêm lời gọi API. Không in liên kết.
 */
export function PaymentStartPanel({ orderId }: PaymentStartPanelProps) {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  const { phase, error, retryable, start } = useStartPayment()
  const started = useRef(false)

  useEffect(() => {
    if (started.current) return
    started.current = true
    void start(orderId)
  }, [orderId, start])

  const cached = queryClient.getQueryData<{ orderCode?: string }>(orderQueryKey(userId, orderId))
  const title = cached?.orderCode ? `Đơn ${cached.orderCode} đã được tạo` : "Đơn đã được tạo"
  const orderLink = (
    <Link to={`/don-hang/${orderId}`} className="text-sm font-medium text-action underline underline-offset-2">
      Xem đơn của tôi
    </Link>
  )

  if (phase === "failed" || phase === "timedOut") {
    const message = phase === "timedOut" ? TIMED_OUT_MESSAGE : error ? commerceErrorMessage(error, "payment") : ""
    const canRetry = phase === "timedOut" || retryable
    return (
      <section className="mx-auto flex w-full max-w-md flex-col items-start gap-3 p-4" aria-live="polite">
        <h1 className="text-xl leading-7 font-semibold">{title}</h1>
        <p role="alert" className="text-base leading-6 text-foreground-muted">
          {message}
        </p>
        <div className="flex flex-wrap items-center gap-4">
          {canRetry ? <Button onClick={() => void start(orderId)}>Thử lại</Button> : null}
          {orderLink}
        </div>
      </section>
    )
  }

  const status = phase === "redirecting" ? "Đang chuyển sang cổng thanh toán" : "Đang chuẩn bị liên kết thanh toán"
  return (
    <section className="mx-auto flex w-full max-w-md flex-col items-start gap-3 p-4" aria-live="polite">
      <h1 className="text-xl leading-7 font-semibold">{title}</h1>
      <p role="status" className="flex items-center gap-2 text-base leading-6 text-foreground-muted">
        <Loader2 className="size-4 animate-spin" aria-hidden="true" />
        <span>{status}</span>
      </p>
    </section>
  )
}
