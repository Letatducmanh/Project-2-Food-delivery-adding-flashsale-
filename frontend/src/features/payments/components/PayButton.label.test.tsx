import { render, screen } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { PayButton } from "@/features/payments/components/PayButton"

// 016: nhãn riêng và rộng hết thẻ cho trang giữ suất; không truyền thì như cũ.

describe("PayButton: nhãn và độ rộng", () => {
  it("không truyền: nhãn và độ rộng như cũ", () => {
    render(<PayButton orderId={61} amount={105000} />)
    expect(screen.getByRole("button").textContent).toBe("Thanh toán 105.000₫")
    expect(screen.getByRole("button").className).not.toContain("w-full")
  })

  it("truyền nhãn và fullWidth", () => {
    render(<PayButton orderId={61} amount={105000} label="Thanh toán qua VNPay · 105.000₫" fullWidth />)
    expect(screen.getByRole("button").textContent).toBe("Thanh toán qua VNPay · 105.000₫")
    expect(screen.getByRole("button").className).toContain("w-full")
  })
})
