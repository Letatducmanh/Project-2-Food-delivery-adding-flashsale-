import { CircleAlert, CircleCheck, CircleX, Clock, Loader2, type LucideIcon } from "lucide-react"
import { useCallback, useEffect, useState, type ReactNode } from "react"
import { Link } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { PageSkeleton } from "@/components/PageSkeleton"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { useOrderDetail } from "@/features/orders/hooks/useOrderDetail"
import type { PaymentStatusView } from "@/features/payments/api/types"
import { isPreparing } from "@/features/payments/api/types"
import { RESULT_POLL_MS, RESULT_WINDOW_MS } from "@/features/payments/constants"
import { usePayment } from "@/features/payments/hooks/usePayment"
import { readPendingOrder } from "@/features/payments/pendingOrder"
import { deriveResultView, type ResultKind } from "@/features/payments/resultView"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"
import { cn } from "@/lib/utils"

// Câu cố định của trang kết quả: specs/012-giao-dien-thanh-toan/contracts/error-messages-delta.md mục 4 (D168).
// Không câu nào chứa "giỏ hàng", "đặt lại", "mua lại" hay liên kết hỗ trợ (SC-006).

type Tone = "success" | "warning" | "danger" | "neutral"

interface Copy {
  title: string
  tone: Tone
  icon: LucideIcon
  spinning?: boolean
  /** Câu phụ; nhận mã đơn và số tiền (đã định dạng) khi có. */
  sub?: (code: string | undefined, amount: string | undefined) => string
}

const COPY: Partial<Record<ResultKind, Copy>> = {
  unknownOrder: {
    title: "Không xác định được đơn",
    tone: "neutral",
    icon: CircleAlert,
    sub: () => "Không tìm thấy đơn cần xem kết quả. Bạn có thể xem trong Đơn của tôi.",
  },
  confirming: {
    title: "Đang xác nhận thanh toán",
    tone: "warning",
    icon: Loader2,
    spinning: true,
    sub: () => "Vui lòng đợi trong giây lát, không đóng trang này.",
  },
  expiring: { title: "Đã quá hạn thanh toán", tone: "warning", icon: Clock, sub: () => "Đơn sắp tự hủy." },
  stalled: {
    title: "Chưa xác nhận được thanh toán",
    tone: "warning",
    icon: Clock,
    sub: () => "Hệ thống chưa nhận được kết quả. Bấm Kiểm tra lại hoặc xem trong Đơn của tôi.",
  },
  paid: {
    title: "Thanh toán thành công",
    tone: "success",
    icon: CircleCheck,
    sub: (code) => (code ? `Đơn ${code} đã được thanh toán và gửi tới quán.` : "Đơn đã được thanh toán và gửi tới quán."),
  },
  paidButCancelled: {
    title: "Đã nhận thanh toán nhưng đơn đã bị hủy",
    tone: "warning",
    icon: CircleAlert,
    sub: (_code, amount) =>
      `Khoản ${amount ?? "đã thanh toán"} sẽ được hoàn lại. Xem chi tiết đơn để theo dõi hoàn tiền.`,
  },
  failed: {
    title: "Thanh toán không thành công",
    tone: "danger",
    icon: CircleX,
    sub: () => "Đơn đã bị hủy và bạn chưa bị trừ tiền.",
  },
  expired: {
    title: "Đơn đã quá hạn thanh toán",
    tone: "danger",
    icon: CircleX,
    sub: () => "Đơn đã bị hủy do quá hạn thanh toán.",
  },
  cancelledByYou: { title: "Bạn đã hủy đơn này", tone: "neutral", icon: CircleX },
  cancelled: { title: "Đơn đã bị hủy", tone: "neutral", icon: CircleX },
}

const TONE_ICON: Record<Tone, string> = {
  success: "text-tone-success-foreground",
  warning: "text-tone-warning-foreground",
  danger: "text-destructive",
  neutral: "text-foreground-muted",
}

const LINK_CLASS =
  "rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"

/**
 * `/thanh-toan/ket-qua` (D168, D169; FR-516–FR-520). Mã đơn lấy từ bộ nhớ phiên (`readPendingOrder`), KHÔNG đọc bất kỳ
 * tham số nào trên địa chỉ (kể cả `vnp_*`). payment-service quyết kết quả; đơn chỉ để hiển thị tên quán, huy hiệu,
 * lý do hủy. Không có nút thanh toán ở bất kỳ trạng thái nào.
 */
export function PaymentResultPage() {
  const [pendingOrderId] = useState(readPendingOrder)
  const { windowExpired, reopen } = useResultWindow()
  const payment = usePayment(pendingOrderId, { pollMs: RESULT_POLL_MS, windowExpired })
  const order = useOrderDetail(pendingOrderId)

  /** "Kiểm tra lại": mở cửa sổ 60 giây mới rồi hỏi ngay một lần. */
  const recheck = () => {
    reopen()
    void payment.refetch()
  }

  const paymentError = payment.data === undefined && payment.error ? (payment.error as ApiError) : null
  const kind = deriveResultView({
    pendingOrderId,
    payment: payment.data,
    paymentError,
    order: order.data,
    windowExpired,
  })

  let body: ReactNode
  if (kind === "loading") {
    body = <PageSkeleton />
  } else if (kind === "error" && paymentError) {
    body = (
      <ErrorState
        message={commerceErrorMessage(paymentError, "paymentStatus")}
        traceId={paymentError.traceId}
        onRetry={() => void payment.refetch()}
        className="max-w-md"
      />
    )
  } else if (kind === "notFound" && paymentError) {
    body = (
      <Card icon={CircleAlert} tone="neutral" title={commerceErrorMessage(paymentError, "paymentStatus")}>
        <Link to="/don-hang" className={LINK_CLASS}>
          Xem đơn của tôi
        </Link>
      </Card>
    )
  } else {
    const copy = COPY[kind]
    const view: PaymentStatusView | undefined =
      payment.data !== undefined && !isPreparing(payment.data) ? payment.data : undefined
    const code = view?.orderCode ?? order.data?.orderCode
    const amount = view ? formatMoney(view.amount) : undefined
    if (copy) {
      body = (
        <Card icon={copy.icon} tone={copy.tone} title={copy.title} spinning={copy.spinning}>
          {copy.sub ? <p className="text-base leading-6 text-foreground-muted">{copy.sub(code, amount)}</p> : null}
          {pendingOrderId === null ? (
            <Link to="/don-hang" className={LINK_CLASS}>
              Xem đơn của tôi
            </Link>
          ) : (
            <>
              <Details code={code} amount={amount} view={view} orderName={order.data?.restaurant.name} orderStatus={order.data?.status} />
              <Actions kind={kind} orderId={pendingOrderId} onRecheck={recheck} />
            </>
          )}
        </Card>
      )
    } else {
      body = null
    }
  }

  return (
    <section className="mx-auto flex w-full max-w-md flex-col gap-4">
      <h1 className="text-2xl leading-8 font-semibold">Kết quả thanh toán</h1>
      {body}
    </section>
  )
}

/**
 * Cửa sổ chờ kết quả 60 giây (D169), đo bằng `performance.now()` (đồng hồ đơn điệu). Một `setTimeout` đặt cờ để giao diện
 * chuyển `stalled` đúng lúc; tab hiện lại thì kiểm bằng đồng hồ vì bộ hẹn giờ của tab ẩn có thể chạy muộn.
 * `reopen` mở cửa sổ mới (nút "Kiểm tra lại").
 */
function useResultWindow() {
  const [windowExpired, setWindowExpired] = useState(false)
  const [round, setRound] = useState(0)

  useEffect(() => {
    const startedAt = performance.now()
    const expire = () => setWindowExpired(true)
    const timer = setTimeout(expire, RESULT_WINDOW_MS)
    const onVisible = () => {
      if (document.visibilityState !== "hidden" && performance.now() - startedAt >= RESULT_WINDOW_MS) expire()
    }
    document.addEventListener("visibilitychange", onVisible)
    return () => {
      clearTimeout(timer)
      document.removeEventListener("visibilitychange", onVisible)
    }
  }, [round])

  const reopen = useCallback(() => {
    setWindowExpired(false)
    setRound((value) => value + 1)
  }, [])

  return { windowExpired, reopen }
}

function Card({
  icon: Icon,
  tone,
  title,
  spinning,
  children,
}: {
  icon: LucideIcon
  tone: Tone
  title: string
  spinning?: boolean
  children: ReactNode
}) {
  return (
    <div className="flex flex-col items-start gap-3 rounded-card border border-border bg-surface p-5">
      <Icon className={cn("size-8", TONE_ICON[tone], spinning && "animate-spin")} aria-hidden="true" />
      <h2 className="text-xl leading-7 font-semibold">{title}</h2>
      {children}
    </div>
  )
}

/**
 * Hành động theo D168: `paid`, `paidButCancelled` chính "Xem đơn hàng" + liên kết "Về trang chủ"; các kết cục hủy chính
 * "Về trang chủ", phụ "Xem đơn hàng"; còn chờ thì chỉ liên kết tới đơn (`stalled` thêm "Kiểm tra lại").
 * KHÔNG có nút thanh toán ở bất kỳ trạng thái nào (FR-520).
 */
function Actions({ kind, orderId, onRecheck }: { kind: ResultKind; orderId: number; onRecheck: () => void }) {
  const orderLink = `/don-hang/${orderId}`
  const isDone = kind === "paid" || kind === "paidButCancelled"
  const isEnded = kind === "failed" || kind === "expired" || kind === "cancelledByYou" || kind === "cancelled"

  if (isDone) {
    return (
      <div className="flex flex-wrap items-center gap-4">
        <Button asChild>
          <Link to={orderLink}>Xem đơn hàng</Link>
        </Button>
        <Link to="/" className={LINK_CLASS}>
          Về trang chủ
        </Link>
      </div>
    )
  }
  if (isEnded) {
    return (
      <div className="flex flex-wrap items-center gap-3">
        <Button asChild>
          <Link to="/">Về trang chủ</Link>
        </Button>
        <Button asChild variant="outline">
          <Link to={orderLink}>Xem đơn hàng</Link>
        </Button>
      </div>
    )
  }
  return (
    <div className="flex flex-wrap items-center gap-4">
      {kind === "stalled" ? <Button onClick={onRecheck}>Kiểm tra lại</Button> : null}
      <Link to={orderLink} className={LINK_CLASS}>
        Xem đơn hàng
      </Link>
    </div>
  )
}

function Details({
  code,
  amount,
  view,
  orderName,
  orderStatus,
}: {
  code: string | undefined
  amount: string | undefined
  view: PaymentStatusView | undefined
  orderName: string | undefined
  orderStatus: string | undefined
}) {
  const paidAt = view?.paidAt ? formatDateTime(view.paidAt) : ""
  const rows: Array<[string, ReactNode]> = []
  if (code) rows.push(["Mã đơn", code])
  if (amount) rows.push(["Số tiền", amount])
  if (paidAt) rows.push(["Thanh toán lúc", paidAt])
  if (orderName) rows.push(["Quán", orderName])
  if (orderStatus) rows.push(["Trạng thái", <StatusBadge key="status" domain="order" value={orderStatus} />])
  if (rows.length === 0) return null
  return (
    <dl className="grid w-full grid-cols-[auto_1fr] gap-x-4 gap-y-2 border-t border-border pt-3 text-base leading-6">
      {rows.map(([label, value]) => (
        <div key={label} className="contents">
          <dt className="text-foreground-muted">{label}</dt>
          <dd className="text-right font-medium">{value}</dd>
        </div>
      ))}
    </dl>
  )
}
