import { render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { useState } from "react"
import { describe, expect, it } from "vitest"
import { MoneyField } from "@/components/MoneyField"

function Sample({ initial = "" }: { initial?: string }) {
  const [value, setValue] = useState(initial)
  const [blurs, setBlurs] = useState(0)
  return (
    <>
      <MoneyField id="gia" label="Giá sale (đồng)" value={value} onValueChange={setValue} onBlur={() => setBlurs((n) => n + 1)} />
      <output>{`${value}|${blurs}`}</output>
    </>
  )
}

const input = () => screen.getByLabelText<HTMLInputElement>("Giá sale (đồng)")
const output = () => screen.getByRole("status").textContent

describe("MoneyField", () => {
  it("ô chữ, bàn phím số", () => {
    render(<Sample />)
    expect(input().type).toBe("text")
    expect(input().inputMode).toBe("numeric")
  })

  it("đang gõ thì giữ nguyên chữ, rời ô mới định dạng", async () => {
    render(<Sample />)
    await userEvent.type(input(), "39000")
    expect(input().value).toBe("39000")
    await userEvent.tab()
    expect(input().value).toBe("39.000")
    expect(output()).toBe("39.000|1")
  })

  it("sai dạng thì rời ô vẫn giữ chữ đã gõ", async () => {
    render(<Sample />)
    await userEvent.type(input(), "39.5")
    await userEvent.tab()
    expect(input().value).toBe("39.5")
  })

  it("gõ chen vào giữa: con trỏ đứng ngay sau chữ vừa gõ", async () => {
    render(<Sample initial="39.000" />)
    await userEvent.type(input(), "1", { initialSelectionStart: 0, initialSelectionEnd: 0 })
    expect(input().value).toBe("139.000")
    expect(input().selectionStart).toBe(1)
    await userEvent.keyboard("2")
    expect(input().value).toBe("1239.000")
    expect(input().selectionStart).toBe(2)
  })
})
