import { FlaskConical } from "lucide-react"
import { useRef, useState, type ReactNode } from "react"
import { Link, useNavigate } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { PageSkeleton } from "@/components/PageSkeleton"
import { Button } from "@/components/ui/button"
import { mockCompletePayment } from "@/features/payments/api/paymentsApi"
import { isPreparing, type MockOutcome } from "@/features/payments/api/types"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"
import { usePayment } from "@/features/payments/hooks/usePayment"
import { readPendingOrder } from "@/features/payments/pendingOrder"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"

const LINK_CLASS =
  "rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"

/**
 * `/thanh-toan/cong-gia-lap` (D167, FR-515): cổng thanh toán giả lập cho môi trường thử (`PAYMENT_PROVIDER=mock`).
 * Mã đơn lấy từ bộ nhớ phiên; mã đơn hiển thị và số tiền lấy từ `GET /payments/orders/{id}`. KHÔNG đọc bất kỳ tham số
 * nào trên địa chỉ (kể cả `vnp_*`): sửa tay địa chỉ không đổi số tiền hay kết quả.
 */
export function MockGatewayPage() {
  const [orderId] = useState(readPendingOrder)
  const payment = usePayment(orderId)
  const navigate = useNavigate()
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<ApiError | null>(null)
  const sending = useRef(false)

  /** Gửi kết quả giả lập; chỉ một lần mỗi lúc, kể cả bấm rất nhanh. Cả hai kết quả đều sang trang kết quả. */
  async function submit(outcome: MockOutcome) {
    if (orderId === null || sending.current) return
    sending.current = true
    setSubmitting(true)
    setSubmitError(null)
    try {
      await mockCompletePayment(orderId, outcome)
      navigate("/thanh-toan/ket-qua", { replace: true })
    } catch (raw) {
      setSubmitError(normalizeAxiosError(raw))
      sending.current = false
      setSubmitting(false)
    }
  }

  let body: ReactNode
  if (orderId === null) {
    body = (
      <Notice message="Không xác định được đơn cần thanh toán.">
        <Link to="/don-hang" className={LINK_CLASS}>
          Xem đơn của tôi
        </Link>
      </Notice>
    )
  } else if (payment.data === undefined && payment.error) {
    const error = payment.error as ApiError
    body =
      error.code === "PAYMENT_NOT_FOUND" ? (
        <Notice message={commerceErrorMessage(error, "mockPayment")}>
          <Link to="/don-hang" className={LINK_CLASS}>
            Xem đơn của tôi
          </Link>
        </Notice>
      ) : (
        <ErrorState
          message={commerceErrorMessage(error, "paymentStatus")}
          traceId={error.traceId}
          onRetry={() => void payment.refetch()}
          className="max-w-md"
        />
      )
  } else if (payment.data === undefined) {
    body = <PageSkeleton />
  } else {
    const view = isPreparing(payment.data) ? undefined : payment.data
    body = (
      <div className="flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-base leading-6">
          <dt className="text-foreground-muted">Mã đơn</dt>
          <dd className="text-right font-medium">{view?.orderCode ?? `#${orderId}`}</dd>
          {view ? (
            <>
              <dt className="text-foreground-muted">Số tiền</dt>
              <dd className="text-right font-medium tabular-nums">{formatMoney(view.amount)}</dd>
            </>
          ) : null}
        </dl>
        {view && view.paymentRemainingSeconds !== null ? (
          <PaymentCountdown remainingSeconds={view.paymentRemainingSeconds} variant="inline" className="self-start" />
        ) : null}
        <SubmitArea error={submitError} submitting={submitting} onSubmit={(outcome) => void submit(outcome)} />
      </div>
    )
  }

  return (
    <section className="mx-auto flex w-full max-w-md flex-col gap-4">
      <h1 className="text-2xl leading-8 font-semibold">Cổng thanh toán giả lập</h1>
      <div className="flex items-center gap-2 rounded-card bg-tone-warning px-4 py-3 text-sm leading-5 font-medium text-tone-warning-foreground">
        <FlaskConical className="size-4 shrink-0" aria-hidden="true" />
        <span>Chế độ thử nghiệm, không trừ tiền thật</span>
      </div>
      {body}
    </section>
  )
}

function Notice({ message, children }: { message: string; children: ReactNode }) {
  return (
    <div className="flex flex-col items-start gap-3 rounded-card border border-border bg-surface p-5">
      <p className="text-base leading-6">{message}</p>
      {children}
    </div>
  )
}

/** Hai nút, hoặc (khi lỗi không thể thử lại) câu lỗi kèm đường đi tiếp theo (error-messages-delta.md mục 3). */
function SubmitArea({
  error,
  submitting,
  onSubmit,
}: {
  error: ApiError | null
  submitting: boolean
  onSubmit: (outcome: MockOutcome) => void
}) {
  const message = error ? commerceErrorMessage(error, "mockPayment") : null
  const toResult = error?.code === "PAYMENT_NOT_PENDING" || error?.code === "PAYMENT_EXPIRED"
  const toOrders = error?.code === "NOT_FOUND" || error?.code === "PAYMENT_NOT_FOUND" || error?.code === "PAYMENT_NOT_ONLINE"

  if (message && (toResult || toOrders)) {
    return (
      <div role="alert" className="flex flex-col items-start gap-3">
        <p className="text-base leading-6">{message}</p>
        {toResult ? (
          <Button asChild>
            <Link to="/thanh-toan/ket-qua">Xem kết quả</Link>
          </Button>
        ) : (
          <Link to="/don-hang" className={LINK_CLASS}>
            Xem đơn của tôi
          </Link>
        )}
      </div>
    )
  }
  return (
    <div className="flex flex-col gap-3">
      {message ? (
        <p role="alert" className="text-sm leading-5 text-destructive">
          {message}
        </p>
      ) : null}
      <Button size="lg" disabled={submitting} onClick={() => onSubmit("SUCCESS")}>
        Thanh toán thành công
      </Button>
      <Button size="lg" variant="outline" disabled={submitting} onClick={() => onSubmit("FAILED")}>
        Thanh toán thất bại
      </Button>
    </div>
  )
}
