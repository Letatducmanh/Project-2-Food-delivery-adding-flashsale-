import { describe, expect, it } from "vitest"

// SC-009, D170 mục 2 và 3: kiểm tĩnh bằng cách đọc mã nguồn, để liên kết thanh toán không có đường nào lọt ra ngoài.
// Đọc tệp bằng `import.meta.glob(?raw)` của Vite: không cần kiểu Node, không thêm gói.

/** Mã nguồn của hai thư mục cần kiểm (lọc bỏ tệp test ở bước dưới): khóa là đường dẫn dạng `/src/features/...`. */
const sourceModules = import.meta.glob<string>(
  ["/src/features/payments/**/*.{ts,tsx}", "/src/features/orders/**/*.{ts,tsx}", "/src/features/flash-sale/**/*.{ts,tsx}"],
  { query: "?raw", import: "default", eager: true }
)

/** Mọi tệp test của frontend. */
const testModules = import.meta.glob<string>("/src/**/*.test.{ts,tsx}", { query: "?raw", import: "default", eager: true })

const sources = Object.entries(sourceModules)
  .filter(([path]) => !/\.test\.[jt]sx?$/.test(path))
  .map(([path, text]) => ({ path: path.replace("/src/", ""), text }))

const PAYMENT_URL_FILES = [
  "features/payments/api/types.ts",
  "features/payments/api/paymentsApi.ts",
  "features/payments/hooks/useStartPayment.ts",
]

const pathsWhere = (test: (text: string) => boolean) => sources.filter((s) => test(s.text)).map((s) => s.path)

describe("vệ sinh liên kết thanh toán: mã nguồn features/payments và features/orders", () => {
  it("quét đủ tệp (không rỗng, có cả hai thư mục, không lẫn tệp test)", () => {
    const names = sources.map((s) => s.path)
    expect(names.length).toBeGreaterThan(10)
    expect(names.some((n) => n.startsWith("features/payments/"))).toBe(true)
    expect(names.some((n) => n.startsWith("features/orders/"))).toBe(true)
    expect(names.filter((n) => /\.test\./.test(n))).toEqual([])
    for (const expected of PAYMENT_URL_FILES) expect(names).toContain(expected)
  })

  it("sessionStorage và localStorage chỉ được dùng trong pendingOrder.ts", () => {
    expect(pathsWhere((t) => /\b(session|local)Storage\./.test(t))).toEqual(["features/payments/pendingOrder.ts"])
  })

  it("không có lệnh console", () => {
    expect(pathsWhere((t) => /\bconsole\./.test(t))).toEqual([])
  })

  it("paymentUrl chỉ xuất hiện ở types.ts, paymentsApi.ts và useStartPayment.ts", () => {
    const offenders = pathsWhere((t) => t.includes("paymentUrl"))
    for (const path of offenders) expect(PAYMENT_URL_FILES).toContain(path)
    expect(offenders).toContain("features/payments/hooks/useStartPayment.ts")
  })

  it("createPaymentLink không nằm trong useMutation", () => {
    expect(pathsWhere((t) => t.includes("createPaymentLink") && /\buseMutation\s*\(/.test(t))).toEqual([])
    expect(pathsWhere((t) => /mutationFn\s*:[^\n]*createPaymentLink/.test(t))).toEqual([])
  })

  it("không đẩy trạng thái lịch sử thủ công (history.pushState, history.replaceState)", () => {
    expect(pathsWhere((t) => /\bhistory\.(push|replace)State\b/.test(t))).toEqual([])
  })
})

describe("vệ sinh liên kết thanh toán: tệp test không chứa liên kết thật", () => {
  // Ghép chuỗi để chính tệp này không tự khớp.
  const REAL_LINK_MARKERS = ["vpcpay.html" + "?", "vnp_Secure" + "Hash="]
  const tests = Object.entries(testModules)

  it("có tệp test để quét", () => {
    expect(tests.length).toBeGreaterThan(30)
  })

  it.each(REAL_LINK_MARKERS)("không tệp test nào chứa %s", (marker) => {
    const offenders = tests.filter(([path, text]) => !path.endsWith("paymentUrlHygiene.test.ts") && text.includes(marker))
    expect(offenders.map(([path]) => path)).toEqual([])
  })
})
