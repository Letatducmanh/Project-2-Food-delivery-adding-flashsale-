import { render, screen } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { QuantityStepper } from "@/components/QuantityStepper"

const button = (name: string) => screen.getByRole("button", { name }) as HTMLButtonElement
const locked = () => ({ minus: button("Giảm số lượng").disabled, plus: button("Tăng số lượng").disabled })
const noop = () => undefined

describe("QuantityStepper", () => {
  it("max 2: ở 2 khóa nút cộng, nút trừ bấm được; ở 1 thì ngược lại", () => {
    const { rerender } = render(<QuantityStepper value={2} max={2} onChange={noop} />)
    expect(locked()).toEqual({ minus: false, plus: true })
    rerender(<QuantityStepper value={1} max={2} onChange={noop} />)
    expect(locked()).toEqual({ minus: true, plus: false })
  })

  it("số đang chọn vượt max (suất vừa tụt): khóa cộng, trừ vẫn bấm được", () => {
    render(<QuantityStepper value={2} max={1} onChange={noop} />)
    expect(locked()).toEqual({ minus: false, plus: true })
  })

  it("không truyền max: vẫn là 99", () => {
    const { rerender } = render(<QuantityStepper value={98} onChange={noop} />)
    expect(locked().plus).toBe(false)
    rerender(<QuantityStepper value={99} onChange={noop} />)
    expect(locked().plus).toBe(true)
  })
})
