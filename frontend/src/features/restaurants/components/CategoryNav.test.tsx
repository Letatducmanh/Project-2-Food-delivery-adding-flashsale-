import { act, render, screen } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { CategoryNav } from "@/features/restaurants/components/CategoryNav"
import type { MenuSection } from "@/features/restaurants/components/MenuSections"

// jsdom không dàn trang và không có IntersectionObserver: dựng bố cục giả theo số đo thật ở trang quán (cửa sổ cao 800,
// mục đầu bắt đầu ở 410). Vùng đọc của CategoryNav là từ 16 tới 45% chiều cao cửa sổ.
const VIEWPORT = 800
const SECTIONS: MenuSection[] = ["Cơm niêu", "Món thêm", "Đồ uống"].map((title, index) => ({
  domId: `muc-${index}`,
  title,
  dishes: [],
}))

let sectionHeight = 0
let pageHeight = 0
let notifyObserver: () => void = () => {}

function rectOf(id: string): DOMRect {
  const top = 410 + SECTIONS.findIndex((section) => section.domId === id) * sectionHeight - window.scrollY
  return new DOMRect(0, top, 500, sectionHeight)
}

class FakeIntersectionObserver {
  private readonly targets: Element[] = []
  constructor(callback: IntersectionObserverCallback) {
    notifyObserver = () =>
      callback(
        this.targets.map((target) => {
          const { top, bottom } = rectOf(target.id)
          return { target, isIntersecting: bottom > 16 && top < VIEWPORT * 0.45 } as unknown as IntersectionObserverEntry
        }),
        this as unknown as IntersectionObserver
      )
  }
  observe(target: Element) {
    this.targets.push(target)
  }
  disconnect() {}
}

function scrollTo(y: number) {
  act(() => {
    vi.stubGlobal("scrollY", y)
    window.dispatchEvent(new Event("scroll"))
    notifyObserver()
  })
}

function renderPage() {
  render(
    <>
      <CategoryNav sections={SECTIONS} />
      {SECTIONS.map((section) => (
        <section key={section.domId} id={section.domId} />
      ))}
    </>
  )
  for (const { domId } of SECTIONS) {
    document.getElementById(domId)!.getBoundingClientRect = () => rectOf(domId)
  }
  act(() => notifyObserver())
}

function activeCategory() {
  return screen.getAllByRole("link").filter((link) => link.getAttribute("aria-current") === "true").map((link) => link.textContent)
}

beforeEach(() => {
  vi.stubGlobal("IntersectionObserver", FakeIntersectionObserver)
  vi.stubGlobal("innerHeight", VIEWPORT)
  vi.stubGlobal("scrollY", 0)
  vi.spyOn(document.documentElement, "scrollHeight", "get").mockImplementation(() => pageHeight)
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe("CategoryNav: mục đang sáng", () => {
  it("cuộn xuống đáy rồi về đầu trang thì sáng danh mục đầu tiên", () => {
    sectionHeight = 600
    pageHeight = 2300
    renderPage()
    scrollTo(1050)
    expect(activeCategory()).toEqual(["Món thêm (0)"])
    scrollTo(1500)
    expect(activeCategory()).toEqual(["Đồ uống (0)"])
    scrollTo(1050)
    scrollTo(0)
    expect(activeCategory()).toEqual(["Cơm niêu (0)"])
  })

  it("trang ngắn không cuộn được thì sáng danh mục đầu tiên, không phải cuối cùng", () => {
    sectionHeight = 100
    pageHeight = VIEWPORT
    renderPage()
    expect(activeCategory()).toEqual(["Cơm niêu (0)"])
  })
})
