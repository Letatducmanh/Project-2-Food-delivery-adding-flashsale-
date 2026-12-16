import { act, render, screen } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { OrderDetail, OrderStatus } from "@/features/orders/api/types"
import { OrderProgress } from "@/features/orders/components/OrderProgress"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"

// T052 (FR-535, D174): số cột theo số bước; đồng hồ nằm dưới bước hiện tại "Chờ thanh toán".

function order(status: OrderStatus, overrides: Partial<OrderDetail> = {}): OrderDetail {
  return {
    status,
    paymentMethod: "COD",
    createdAt: "2026-12-08T03:00:00Z",
    confirmedAt: null,
    preparingAt: null,
    deliveringAt: null,
    completedAt: null,
    cancelReason: null,
    cancelNote: null,
    cancelledAt: null,
    timeline: [],
    ...overrides,
  } as OrderDetail
}

const columns = () => screen.getByRole("list").getAttribute("style") ?? ""

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

describe("OrderProgress", () => {
  it("đơn COD: năm cột, năm bước", () => {
    render(<OrderProgress order={order("PENDING_CONFIRMATION")} />)
    expect(columns()).toMatch(/repeat\(5, minmax\(0(px)?, 1fr\)\)/)
    expect(screen.getAllByRole("listitem")).toHaveLength(5)
  })

  it("đơn VNPAY: bảy cột, bảy bước", () => {
    render(<OrderProgress order={order("PENDING_PAYMENT", { paymentMethod: "VNPAY" })} />)
    expect(columns()).toMatch(/repeat\(7, minmax\(0(px)?, 1fr\)\)/)
    expect(screen.getAllByRole("listitem")).toHaveLength(7)
    expect(screen.getByText("Đã thanh toán")).toBeTruthy()
  })

  it("không còn lớp grid-cols-5 cứng", () => {
    render(<OrderProgress order={order("PENDING_CONFIRMATION")} />)
    expect(screen.getByRole("list").className).not.toContain("grid-cols-5")
  })

  it("đơn VNPAY chờ thanh toán: bước hiện tại 'Chờ thanh toán' có đồng hồ currentExtra", async () => {
    render(
      <OrderProgress
        order={order("PENDING_PAYMENT", { paymentMethod: "VNPAY" })}
        currentExtra={<PaymentCountdown remainingSeconds={480} variant="block" />}
      />
    )
    const current = screen.getAllByRole("listitem").find((item) => item.getAttribute("aria-current") === "step")
    expect(current?.textContent).toContain("Chờ thanh toán")
    expect(current?.textContent).toContain("08:00")
    await act(async () => {
      await vi.advanceTimersByTimeAsync(3000)
    })
    expect(current?.textContent).toContain("07:57")
  })

  it("đơn VNPAY đã trả: dùng paidAt của payment cho bước 'Đã thanh toán'", () => {
    render(
      <OrderProgress
        order={order("PENDING_CONFIRMATION", {
          paymentMethod: "VNPAY",
          timeline: [{ fromStatus: null, toStatus: "PENDING_CONFIRMATION", actorType: "SYSTEM", note: null, at: "2026-12-08T03:02:30Z" }],
        })}
        payment={{ paidAt: "2026-12-08T03:01:00Z" }}
      />
    )
    expect(screen.getAllByRole("listitem")).toHaveLength(7)
    expect(screen.getByText("10:01")).toBeTruthy() // paidAt 03:01Z = 10:01 giờ Việt Nam
    expect(screen.getByText("10:02")).toBeTruthy() // mốc "Chờ quán xác nhận" lấy từ timeline
  })

  it("đơn VNPAY bị hủy khi chờ thanh toán: bảy cột, bước 'Chờ thanh toán' rồi 'Đã hủy'", () => {
    render(
      <OrderProgress
        order={order("CANCELLED", { paymentMethod: "VNPAY", cancelReason: "PAYMENT_TIMEOUT", cancelledAt: "2026-12-08T03:11:00Z" })}
      />
    )
    expect(columns()).toMatch(/repeat\(7, minmax\(0(px)?, 1fr\)\)/)
    expect(screen.getAllByRole("listitem")).toHaveLength(2)
    expect(screen.getByText("Đã hủy")).toBeTruthy()
  })
})
