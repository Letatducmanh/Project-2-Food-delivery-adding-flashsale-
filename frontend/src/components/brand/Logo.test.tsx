import { render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router"
import { describe, expect, it } from "vitest"
import { BRAND_NAME } from "@/lib/constants"
import { Logo } from "@/components/brand/Logo"

function renderLogo(props: Parameters<typeof Logo>[0] = {}) {
  return render(
    <MemoryRouter>
      <Logo {...props} />
    </MemoryRouter>
  )
}

describe("Logo", () => {
  it("tên thương hiệu là DishDy và chữ wordmark (hai nửa ghép lại) đúng tên đó", () => {
    expect(BRAND_NAME).toBe("DishDy")
    const { container } = renderLogo()
    expect(container.textContent).toBe(BRAND_NAME)
  })

  it("là liên kết về trang chủ có tên truy cập 'DishDy, về trang chủ'", () => {
    renderLogo()
    const link = screen.getByRole("link", { name: "DishDy, về trang chủ" })
    expect(link.getAttribute("href")).toBe("/")
  })

  it("có chữ DishDy; hình xe máy là trang trí (alt rỗng, aria-hidden, có width/height)", () => {
    const { container } = renderLogo()
    expect(container.textContent).toContain("DishDy")
    const img = container.querySelector("img")
    expect(img?.getAttribute("alt")).toBe("")
    expect(img?.getAttribute("aria-hidden")).toBe("true")
    expect(img?.getAttribute("width")).toBe("42")
    expect(img?.getAttribute("height")).toBe("32")
  })

  it("cỡ lớn (24px) tô cam chữ 'Dy'; cỡ nhỏ (<24px) toàn chữ tối, không cam", () => {
    const large = renderLogo({ size: "lg" })
    expect(large.container.querySelector(".text-logo")?.textContent).toBe("Dy")
    large.unmount()
    const small = renderLogo({ size: "sm" })
    expect(small.container.querySelector(".text-logo")).toBeNull()
  })

  it("cỡ auto: chữ cam chỉ bật từ breakpoint sm (≥640px, chữ 24px); dưới đó chữ 20px toàn màu tối", () => {
    const { container } = renderLogo({ size: "auto" })
    const accent = [...container.querySelectorAll("span span")].find((el) => el.textContent === "Dy")
    expect(accent?.className).toBe("sm:text-logo")
    expect(accent?.classList.contains("text-logo")).toBe(false)
    expect(screen.getByRole("link", { name: "DishDy, về trang chủ" }).className).toContain("text-xl")
  })

  it("nhận đường dẫn đích khác (trang chủ của chủ nhà hàng)", () => {
    renderLogo({ to: "/nha-hang/ho-so" })
    expect(screen.getByRole("link", { name: "DishDy, về trang chủ" }).getAttribute("href")).toBe("/nha-hang/ho-so")
  })
})
