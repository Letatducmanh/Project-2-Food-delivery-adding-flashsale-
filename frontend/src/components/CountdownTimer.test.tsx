import { render, screen } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { CountdownTimer } from "@/components/CountdownTimer"

const NOW = "2026-12-27T05:00:00Z"
const timer = () => screen.getByRole("timer")

describe("CountdownTimer: đổi chữ Sắp hết và Đã hết hạn", () => {
  it("chữ riêng hiện ở cả nội dung lẫn nhãn đọc màn hình", () => {
    const texts = { urgentText: "Sắp mở", expiredText: "Đang mở phiên…" }
    const { rerender } = render(<CountdownTimer expiresAt="2026-12-27T05:00:45Z" serverNow={NOW} {...texts} />)
    expect(timer().textContent).toBe("00:45Sắp mở")
    expect(timer().getAttribute("aria-label")).toBe("Còn 00:45, sắp mở")
    rerender(<CountdownTimer expiresAt={NOW} serverNow={NOW} {...texts} />)
    expect(timer().textContent).toBe("Đang mở phiên…")
    expect(timer().getAttribute("aria-label")).toBe("Đang mở phiên…")
  })

  it("không truyền: giữ chữ cũ, không có biểu tượng", () => {
    const { rerender } = render(<CountdownTimer variant="flash" expiresAt="2026-12-27T05:00:45Z" serverNow={NOW} />)
    expect(timer().getAttribute("aria-label")).toBe("Còn 00:45, sắp hết")
    expect(timer().textContent).toBe("00:45Sắp hết")
    expect(timer().querySelector("svg")).toBeNull()
    rerender(<CountdownTimer variant="flash" expiresAt={NOW} serverNow={NOW} />)
    expect(timer().getAttribute("aria-label")).toBe("Đã hết hạn")
  })

  it("dòng chữ cỡ nhỏ: số là chữ thường, không đậm; mặc định vẫn đậm", () => {
    const { rerender } = render(<CountdownTimer size="sm" expiresAt="2026-12-27T05:10:00Z" serverNow={NOW} />)
    expect(screen.getByText("10:00").className).not.toContain("font-bold")
    rerender(<CountdownTimer expiresAt="2026-12-27T05:10:00Z" serverNow={NOW} />)
    expect(screen.getByText("10:00").className).toContain("font-bold")
  })

  it("viên tối cỡ nhỏ có biểu tượng đồng hồ", () => {
    render(<CountdownTimer variant="flash" size="sm" expiresAt="2026-12-27T05:10:00Z" serverNow={NOW} />)
    expect(timer().querySelector("svg")).not.toBeNull()
  })
})
