import { describe, expect, it } from "vitest"

// Kiểm tĩnh mã nguồn các thư mục của khu chủ quán (tính năng 017), theo mẫu flashSaleHygiene.test.ts.
const modules = import.meta.glob<string>(
  [
    "/src/features/merchant-orders/**/*.{ts,tsx}",
    "/src/features/merchant-restaurant/**/*.{ts,tsx}",
    "/src/features/merchant-flash-sale/**/*.{ts,tsx}",
    "/src/features/merchant-dishes/**/*.{ts,tsx}",
    "/src/features/merchant-menu-categories/**/*.{ts,tsx}",
  ],
  { query: "?raw", import: "default", eager: true }
)
const sources = Object.entries(modules).filter(([path]) => !/\.test\.[jt]sx?$|\/testData\.ts$/.test(path))

describe("vệ sinh mã nguồn khu chủ quán", () => {
  it("quét đủ cả năm thư mục", () => {
    expect(sources.filter(([path]) => path.includes("/merchant-orders/")).length).toBeGreaterThan(5)
    expect(sources.filter(([path]) => path.includes("/merchant-restaurant/")).length).toBeGreaterThan(2)
    expect(sources.filter(([path]) => path.includes("/merchant-flash-sale/")).length).toBeGreaterThan(5)
    expect(sources.filter(([path]) => path.includes("/merchant-dishes/")).length).toBeGreaterThan(15)
    expect(sources.filter(([path]) => path.includes("/merchant-menu-categories/")).length).toBeGreaterThan(4)
  })

  it("Flash Sale của quán không tự tính phần trăm giảm", () => {
    const flashSale = sources.filter(([path]) => path.includes("/merchant-flash-sale/"))
    expect(flashSale.filter(([, text]) => /Math\.|\* 100|\/ 100|<PriceTag(?![^>]*discountPercent)/.test(text)).map(([path]) => path)).toEqual([])
  })

  it.each([
    ["bộ nhớ trình duyệt", /\b(local|session)Storage\b/],
    ["console", /\bconsole\./],
    ["giờ máy khách", /\bDate\.now\b|new Date\(\)/],
    ["lời gọi thanh toán", /payment-service|paymentUrl|createPaymentLink/],
    ["mã màu", /#[0-9a-f]{3,8}\b|\b(rgb|hsl|oklch)\(/i],
    ["số phút viết cứng", /\b\d+ phút/],
  ])("không có %s", (_name, pattern) => {
    expect(sources.filter(([, text]) => pattern.test(text)).map(([path]) => path)).toEqual([])
  })
})
