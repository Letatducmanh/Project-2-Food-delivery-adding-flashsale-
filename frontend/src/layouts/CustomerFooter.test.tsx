import { render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { resetSessionStoreForTests } from "@/features/auth/session/sessionStore"
import { CustomerFooter } from "@/layouts/CustomerFooter"

// T043 (FR-513): chân trang nói đúng hai cách thanh toán đang có.

beforeEach(() => resetSessionStoreForTests())
afterEach(() => resetSessionStoreForTests())

describe("CustomerFooter", () => {
  it("ghi 'Thanh toán COD hoặc VNPay', không còn câu chỉ nói COD", () => {
    render(
      <MemoryRouter>
        <CustomerFooter />
      </MemoryRouter>
    )
    const text = screen.getByRole("contentinfo").textContent ?? ""
    expect(text).toContain("Thanh toán COD hoặc VNPay")
    expect(text).not.toContain("Thanh toán khi nhận hàng (COD)")
  })
})
