import { useCallback, useEffect, useRef, useState } from "react"
import { createPaymentLink } from "@/features/payments/api/paymentsApi"
import { isLinkPreparing } from "@/features/payments/api/types"
import { PREPARING_MAX_S, PREPARING_MIN_S, PREPARING_TOTAL_MS } from "@/features/payments/constants"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { rememberPendingOrder } from "@/features/payments/pendingOrder"
import { ApiError, normalizeAxiosError } from "@/lib/errors"

export type StartPhase = "idle" | "creating" | "preparing" | "redirecting" | "failed" | "timedOut"

export interface StartState {
  phase: StartPhase
  /** Chỉ có khi `phase = "failed"`. */
  error: ApiError | null
  /** Có nên hiện "Thử lại" (D172). */
  retryable: boolean
}

const IDLE: StartState = { phase: "idle", error: null, retryable: false }

/**
 * Lỗi lấy liên kết thanh toán thử lại được (D172): mạng, hết giờ, 429, 5xx (gồm `503 PAYMENT_NOT_CONFIGURED`).
 * `PAYMENT_NOT_ONLINE`, `PAYMENT_NOT_PENDING`, `PAYMENT_EXPIRED`, `PAYMENT_NOT_FOUND` và 4xx khác thì không.
 */
export function isRetryablePaymentError(error: ApiError): boolean {
  return error.kind === "network" || error.kind === "timeout" || error.status === 429 || (error.status ?? 0) >= 500
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, Number.isFinite(value) ? value : min))
}

/**
 * Bắt đầu thanh toán một đơn (specs/012-giao-dien-thanh-toan/research.md D170, D172).
 * KHÔNG dùng `useMutation`: bộ nhớ đệm mutation giữ `data` (có liên kết thanh toán) đến 5 phút. Liên kết chỉ là biến cục
 * bộ của hàm, đi thẳng tới `gatewayNavigator.go`; không vào state, ref, bộ nhớ đệm, địa chỉ hay log.
 * - Lời gọi thứ hai khi đang chạy nhận lại đúng lời hứa đang chạy, không gửi thêm yêu cầu.
 * - `PREPARING`: thử lại theo `retryAfterSeconds` kẹp 1–5 giây, tổng tối đa 15 giây rồi `timedOut`.
 * - "Thử lại" là gọi `start` lại với cùng mã đơn: chỉ lặp bước lấy liên kết, không bao giờ đặt đơn mới.
 * - Trang được phục hồi từ bộ nhớ lui/tiến (`pageshow` có `persisted`) thì `redirecting` về `idle`.
 */
export function useStartPayment() {
  const [state, setState] = useState<StartState>(IDLE)
  const inflight = useRef<Promise<void> | null>(null)
  const mounted = useRef(true)
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const wake = useRef<(() => void) | null>(null)

  useEffect(() => {
    mounted.current = true
    const onPageShow = (event: Event) => {
      if ((event as PageTransitionEvent).persisted) {
        setState((current) => (current.phase === "redirecting" ? IDLE : current))
      }
    }
    window.addEventListener("pageshow", onPageShow)
    return () => {
      mounted.current = false
      window.removeEventListener("pageshow", onPageShow)
      if (timer.current !== null) clearTimeout(timer.current)
      timer.current = null
      wake.current?.()
      wake.current = null
    }
  }, [])

  /** Chờ `ms`; trả `false` nếu bị hủy vì hủy gắn. */
  const sleep = useCallback((ms: number): Promise<boolean> => {
    return new Promise<boolean>((resolve) => {
      wake.current = () => resolve(false)
      timer.current = setTimeout(() => {
        timer.current = null
        wake.current = null
        resolve(true)
      }, ms)
    })
  }, [])

  const run = useCallback(
    async (orderId: number): Promise<void> => {
      const startedAt = performance.now()
      setState({ phase: "creating", error: null, retryable: false })
      for (;;) {
        let response
        try {
          response = await createPaymentLink(orderId)
        } catch (raw) {
          if (!mounted.current) return
          const error = normalizeAxiosError(raw)
          setState({ phase: "failed", error, retryable: isRetryablePaymentError(error) })
          return
        }
        if (!mounted.current) return

        if (!isLinkPreparing(response)) {
          // Nhớ mã đơn (đồng bộ) rồi mới chuyển trang. Liên kết chỉ nằm trong biến `response` này.
          rememberPendingOrder(orderId)
          setState({ phase: "redirecting", error: null, retryable: false })
          try {
            gatewayNavigator.go(response.paymentUrl)
          } catch {
            const error = new ApiError({ kind: "http", status: 500, message: "Không mở được cổng thanh toán" })
            setState({ phase: "failed", error, retryable: true })
          }
          return
        }

        const waitMs = clamp(response.retryAfterSeconds, PREPARING_MIN_S, PREPARING_MAX_S) * 1000
        if (performance.now() - startedAt + waitMs > PREPARING_TOTAL_MS) {
          setState({ phase: "timedOut", error: null, retryable: true })
          return
        }
        setState({ phase: "preparing", error: null, retryable: false })
        if (!(await sleep(waitMs))) return
      }
    },
    [sleep]
  )

  const start = useCallback(
    (orderId: number): Promise<void> => {
      if (inflight.current) return inflight.current
      const promise = run(orderId).finally(() => {
        inflight.current = null
      })
      inflight.current = promise
      return promise
    },
    [run]
  )

  return { ...state, start }
}
