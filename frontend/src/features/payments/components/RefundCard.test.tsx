import { render, screen, within } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { RefundCard } from "@/features/payments/components/RefundCard"
import type { RefundView } from "@/features/payments/refundView"
import { getStatusInfo } from "@/lib/status"

// T058 (FR-552–FR-554, D176, error-messages-delta.md mục 5): khối "Hoàn tiền" ở chi tiết đơn VNPAY.
// Nhãn huy hiệu chỉ ở lib/status.ts (domain refund); câu của khối ở RefundCard; số tiền là `amount` của server.

const CODE = "DH-0061"
const view = (kind: RefundView["kind"], extra: Partial<RefundView> = {}): RefundView => ({
  kind,
  amount: 105000,
  lateExplanation: false,
  ...extra,
})
const text = () => document.body.textContent ?? ""

describe("RefundCard: ba trạng thái", () => {
  it("pending: huy hiệu 'Đang hoàn tiền' và câu đang hoàn kèm số tiền của server", () => {
    render(<RefundCard view={view("pending")} orderCode={CODE} />)
    expect(screen.getByRole("heading", { name: "Hoàn tiền" })).toBeTruthy()
    expect(screen.getByText("Đang hoàn tiền")).toBeTruthy()
    expect(screen.getByText("Hệ thống đang hoàn 105.000₫ về phương thức bạn đã thanh toán.")).toBeTruthy()
  })

  it("success: huy hiệu 'Đã hoàn tiền' và câu đã hoàn", () => {
    render(<RefundCard view={view("success")} orderCode={CODE} />)
    expect(screen.getByText("Đã hoàn tiền")).toBeTruthy()
    expect(screen.getByText("Đã hoàn 105.000₫ về phương thức bạn đã thanh toán.")).toBeTruthy()
  })

  it("failed: huy hiệu 'Chưa hoàn được' và đúng câu lời nhắn, có mã đơn", () => {
    render(<RefundCard view={view("failed")} orderCode={CODE} />)
    expect(screen.getByText("Chưa hoàn được")).toBeTruthy()
    expect(
      screen.getByText(
        "Bạn đã thanh toán 105.000₫ nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn DH-0061."
      )
    ).toBeTruthy()
  })

  it("số tiền lấy từ view.amount (server), không cố định", () => {
    render(<RefundCard view={view("pending", { amount: 250000 })} orderCode={CODE} />)
    expect(text()).toContain("250.000₫")
    expect(text()).not.toContain("105.000₫")
  })

  it("nhãn huy hiệu khớp lib/status.ts (domain refund), không đặt nhãn tại chỗ", () => {
    const { rerender } = render(<RefundCard view={view("pending")} orderCode={CODE} />)
    expect(screen.getByText(getStatusInfo("refund", "PENDING").label)).toBeTruthy()
    rerender(<RefundCard view={view("success")} orderCode={CODE} />)
    expect(screen.getByText(getStatusInfo("refund", "SUCCESS").label)).toBeTruthy()
    rerender(<RefundCard view={view("failed")} orderCode={CODE} />)
    expect(screen.getByText(getStatusInfo("refund", "FAILED").label)).toBeTruthy()
  })
})

describe("RefundCard: chữ cấm và không có đường dẫn", () => {
  it.each(["pending", "success", "failed"] as const)("%s: không có thẻ a, nút, và không có chữ hứa thời gian hay liên hệ", (kind) => {
    const { container } = render(<RefundCard view={view(kind, { lateExplanation: kind !== "failed" })} orderCode={CODE} />)
    expect(container.querySelector("a")).toBeNull()
    expect(screen.queryByRole("link")).toBeNull()
    expect(screen.queryByRole("button")).toBeNull()
    expect(text()).not.toMatch(/phút|giờ|ngày|liên hệ|hỗ trợ|hotline|điện thoại/i)
  })

  it("failed: không có số điện thoại hay email", () => {
    render(<RefundCard view={view("failed")} orderCode={CODE} />)
    expect(text()).not.toMatch(/\d{9,}|@/)
  })
})

describe("RefundCard: thanh toán đến muộn (LATE_PAYMENT)", () => {
  it("pending có thêm câu giải thích đơn đã hủy trước khi nhận thanh toán", () => {
    render(<RefundCard view={view("pending", { lateExplanation: true })} orderCode={CODE} />)
    expect(
      screen.getByText("Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại.")
    ).toBeTruthy()
    expect(screen.getByText("Hệ thống đang hoàn 105.000₫ về phương thức bạn đã thanh toán.")).toBeTruthy()
  })

  it("success có thêm câu giải thích", () => {
    render(<RefundCard view={view("success", { lateExplanation: true })} orderCode={CODE} />)
    expect(screen.getByText(/Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn/)).toBeTruthy()
  })

  it("không phải LATE_PAYMENT thì không có câu thêm", () => {
    render(<RefundCard view={view("pending")} orderCode={CODE} />)
    expect(text()).not.toContain("trước khi hệ thống nhận được thanh toán")
  })

  it("failed không thêm câu 'được hoàn lại' (tiền chưa hoàn được, câu đó sẽ sai)", () => {
    render(<RefundCard view={view("failed", { lateExplanation: true })} orderCode={CODE} />)
    expect(text()).not.toContain("khoản này được hoàn lại")
  })
})

describe("RefundCard: không có khối và lỗi tải", () => {
  it("kind none, không lỗi: không hiện gì", () => {
    const { container } = render(<RefundCard view={view("none", { amount: 0 })} orderCode={CODE} />)
    expect(container.textContent).toBe("")
  })

  it("lỗi tải (chưa có dữ liệu): một dòng nhỏ 'Chưa tải được thông tin hoàn tiền, sẽ thử lại', không nói chưa hoàn", () => {
    render(<RefundCard view={view("none", { amount: 0 })} orderCode={CODE} loadError />)
    expect(screen.getByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeTruthy()
    expect(text()).not.toContain("Chưa hoàn được")
    expect(screen.queryByRole("heading", { name: "Hoàn tiền" })).toBeNull()
  })

  it("lỗi khi làm mới nhưng đã có dữ liệu: vẫn hiện khối, không hiện dòng lỗi", () => {
    render(<RefundCard view={view("pending")} orderCode={CODE} loadError />)
    expect(screen.getByText("Đang hoàn tiền")).toBeTruthy()
    expect(screen.queryByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeNull()
  })

  it("khối có vùng được gắn nhãn 'Hoàn tiền'", () => {
    render(<RefundCard view={view("success")} orderCode={CODE} />)
    const region = screen.getByRole("region", { name: "Hoàn tiền" })
    expect(within(region).getByText("Đã hoàn tiền")).toBeTruthy()
  })
})
