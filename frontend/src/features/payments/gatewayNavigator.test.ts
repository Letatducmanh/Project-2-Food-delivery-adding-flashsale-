import { afterEach, describe, expect, it, vi } from "vitest"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"

// D170: chuyển cả trang sang liên kết thanh toán, chỉ http hoặc https, không window.open, không router.
// Liên kết dùng token sinh ngẫu nhiên lúc chạy: không phải liên kết thật, không viết cố định trong tệp.

afterEach(() => {
  vi.restoreAllMocks()
})

function fakeLink(scheme: "https" | "http") {
  return `${scheme}://gateway.test.invalid/pay?token=${crypto.randomUUID()}`
}

describe("gatewayNavigator.go (D170)", () => {
  it.each(["https", "http"] as const)("%s: chuyển đúng một lần với đúng liên kết", (scheme) => {
    const assign = vi.spyOn(gatewayNavigator, "assign").mockImplementation(() => {})
    const url = fakeLink(scheme)
    gatewayNavigator.go(url)
    expect(assign).toHaveBeenCalledTimes(1)
    expect(assign).toHaveBeenCalledWith(url)
  })

  it.each([
    ["javascript:", "javascript:alert(1)"],
    ["data:", "data:text/html,<b>x</b>"],
    ["ftp:", "ftp://gateway.test.invalid/x"],
    ["file:", "file:///etc/passwd"],
    ["chuỗi rỗng", ""],
    ["chuỗi không phải URL", "không phải liên kết"],
    ["đường tương đối", "/thanh-toan/ket-qua"],
  ])("%s: ném lỗi và không chuyển", (_name, url) => {
    const assign = vi.spyOn(gatewayNavigator, "assign").mockImplementation(() => {})
    expect(() => gatewayNavigator.go(url)).toThrow()
    expect(assign).not.toHaveBeenCalled()
  })

  it("lỗi ném ra không chứa liên kết (tránh lọt vào log hay giao diện)", () => {
    vi.spyOn(gatewayNavigator, "assign").mockImplementation(() => {})
    const url = `javascript:void('${crypto.randomUUID()}')`
    try {
      gatewayNavigator.go(url)
      expect.unreachable()
    } catch (error) {
      expect(String((error as Error).message)).not.toContain(url)
    }
  })

  it("không dùng window.open", () => {
    vi.spyOn(gatewayNavigator, "assign").mockImplementation(() => {})
    const open = vi.spyOn(window, "open").mockImplementation(() => null)
    gatewayNavigator.go(fakeLink("https"))
    expect(open).not.toHaveBeenCalled()
  })
})
