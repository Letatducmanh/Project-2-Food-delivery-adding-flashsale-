import { render } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { PriceTag } from "@/components/PriceTag"

describe("PriceTag", () => {
  it("8.000 trên 10.000 với discountPercent 20 của máy chủ: hiện -20%", () => {
    const { container } = render(<PriceTag amount={8000} originalAmount={10000} discountPercent={20} />)
    expect(container.textContent).toContain("-20%")
    expect(container.textContent).not.toContain("-19%")
  })

  it("không truyền discountPercent: giữ cách hiển thị cũ", () => {
    const { container } = render(<PriceTag amount={49000} originalAmount={65000} />)
    expect(container.textContent).toContain("-24%")
  })
})
