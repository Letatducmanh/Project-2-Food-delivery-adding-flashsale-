import { describe, expect, it } from "vitest"

// Kiểm tĩnh mã nguồn khu quản trị (tính năng 018), theo mẫu merchantOrdersHygiene.test.ts.
const modules = import.meta.glob<string>(["/src/features/admin-*/**/*.{ts,tsx}", "/src/layouts/AdminLayout.tsx"], {
  query: "?raw",
  import: "default",
  eager: true,
})
const sources = Object.entries(modules).filter(([path]) => !/\.test\.[jt]sx?$|\/testData\.ts$/.test(path))

describe("vệ sinh mã nguồn khu quản trị", () => {
  it("quét đủ thư mục và khung", () => {
    expect(sources.filter(([path]) => path.includes("/admin-restaurants/")).length).toBeGreaterThan(12)
    expect(sources.filter(([path]) => path.includes("/admin-dishes/")).length).toBeGreaterThan(12)
    expect(sources.filter(([path]) => path.includes("/admin-flash-sale/")).length).toBeGreaterThan(12)
    expect(sources.filter(([path]) => path.includes("/admin-refunds/")).length).toBeGreaterThan(6)
    expect(sources.filter(([path]) => path.includes("/admin-shared/")).length).toBeGreaterThan(6)
    expect(sources.some(([path]) => path.endsWith("/AdminLayout.tsx"))).toBe(true)
  })

  it.each([
    ["bộ nhớ trình duyệt", /\b(local|session)Storage\b/],
    ["console", /\bconsole\./],
    ["giờ máy khách", /\bDate\.now\b|new Date\(\)/],
    ["mã màu", /#[0-9a-f]{3,8}\b|\b(rgb|hsl|oklch)\(/i],
    ["mở cửa sổ mới", /window\.open|target="_blank"/],
    ["chèn HTML", /dangerouslySetInnerHTML|innerHTML/],
    ["đường của chủ quán", /restaurants\/me\b/],
    ["biểu tượng thùng rác", /Trash/],
  ])("không có %s", (_name, pattern) => {
    expect(sources.filter(([, text]) => pattern.test(text)).map(([path]) => path)).toEqual([])
  })
})
