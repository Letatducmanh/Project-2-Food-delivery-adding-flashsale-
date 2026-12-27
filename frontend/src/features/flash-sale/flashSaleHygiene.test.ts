import { describe, expect, it } from "vitest"

// Kiểm tĩnh mã nguồn features/flash-sale: không bộ nhớ trình duyệt, không console, không giờ máy khách, không liên kết thanh toán.
const modules = import.meta.glob<string>("/src/features/flash-sale/**/*.{ts,tsx}", { query: "?raw", import: "default", eager: true })
const sources = Object.entries(modules).filter(([path]) => !/\.test\.[jt]sx?$|\/testData\.ts$/.test(path))

describe("vệ sinh mã nguồn features/flash-sale", () => {
  it("quét đủ tệp", () => {
    expect(sources.length).toBeGreaterThan(5)
  })

  it.each([
    ["bộ nhớ trình duyệt", /\b(local|session)Storage\b/],
    ["console", /\bconsole\./],
    ["giờ máy khách", /\bDate\.now\b|new Date\(\)/],
    ["liên kết thanh toán", /paymentUrl|createPaymentLink/],
    ["mã màu", /#[0-9a-f]{3,8}\b|\b(rgb|hsl|oklch)\(/i],
  ])("không có %s", (_name, pattern) => {
    expect(sources.filter(([, text]) => pattern.test(text)).map(([path]) => path)).toEqual([])
  })
})
