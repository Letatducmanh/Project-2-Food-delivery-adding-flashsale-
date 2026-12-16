import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook } from "@testing-library/react"
import { StrictMode, useEffect, type ReactNode } from "react"
import { MemoryRouter, useLocation } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { useStartPayment } from "@/features/payments/hooks/useStartPayment"
import { PENDING_ORDER_KEY, readPendingOrder } from "@/features/payments/pendingOrder"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

// D170, D172: bắt đầu thanh toán. Liên kết thanh toán là liên kết GIẢ với token sinh ngẫu nhiên lúc chạy (SC-009).

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const LINK_URL = "/api/payment-service/payments/orders/61/payment-link"

let mock: MockAdapter
let uninstall: () => void
let client: QueryClient
let token: string
let fakeUrl: string
let locationNow: { pathname: string; search: string; state: unknown } | null

function issued(): Reply {
  return {
    status: 201,
    data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: fakeUrl, expiresAt: "2026-12-16T09:40:00Z" },
  }
}

const preparing = (retryAfterSeconds = 2): Reply => ({
  status: 200,
  data: { orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds },
})

function failure(status: number, code: string): Reply {
  return { status, data: { code, message: "x" } }
}

function Probe() {
  const location = useLocation()
  useEffect(() => {
    locationNow = { pathname: location.pathname, search: location.search, state: location.state }
  })
  return null
}

function setup(respond: Scenario["respond"], { strict = false }: { strict?: boolean } = {}) {
  mock = createMockAdapter([{ method: "POST", url: LINK_URL, respond }])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => {
    const tree = (
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={["/thanh-toan"]}>
          <Probe />
          {children}
        </MemoryRouter>
      </QueryClientProvider>
    )
    return strict ? <StrictMode>{tree}</StrictMode> : tree
  }
  return renderHook(() => useStartPayment(), { wrapper: Wrapper })
}

const posts = () => mock.count("POST", LINK_URL)

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

let go: ReturnType<typeof vi.spyOn>

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
  sessionStorage.clear()
  token = crypto.randomUUID()
  fakeUrl = `https://gateway.test.invalid/pay?token=${token}`
  locationNow = null
  go = vi.spyOn(gatewayNavigator, "go").mockImplementation(() => {})
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
  vi.restoreAllMocks()
  sessionStorage.clear()
  vi.useRealTimers()
})

describe("useStartPayment: đường thành công (D172)", () => {
  it("201: nhớ mã đơn rồi mới chuyển cổng, đúng một lần, phase redirecting", async () => {
    go.mockImplementation(() => {
      // Mã đơn phải đã được ghi trước khi chuyển (D170, D171).
      expect(readPendingOrder()).toBe(61)
    })
    const { result } = setup(issued())
    expect(result.current.phase).toBe("idle")
    await act(async () => {
      await result.current.start(61)
    })
    expect(posts()).toBe(1)
    expect(go).toHaveBeenCalledTimes(1)
    expect(go).toHaveBeenCalledWith(fakeUrl)
    expect(result.current.phase).toBe("redirecting")
    expect(sessionStorage.getItem(PENDING_ORDER_KEY)).toBe("61")
  })

  it("phase creating trong lúc chờ phản hồi", async () => {
    const { result } = setup(issued())
    mock = createMockAdapter([{ method: "POST", url: LINK_URL, respond: issued(), delayMs: 500 }])
    http.defaults.adapter = mock.adapter
    act(() => {
      void result.current.start(61)
    })
    expect(result.current.phase).toBe("creating")
    await advance(600)
    expect(result.current.phase).toBe("redirecting")
  })

  it("gọi start nhiều lần liên tiếp: chỉ một POST, cùng một lời hứa", async () => {
    const { result } = setup(issued())
    await act(async () => {
      const a = result.current.start(61)
      const b = result.current.start(61)
      const c = result.current.start(61)
      await Promise.all([a, b, c])
    })
    expect(posts()).toBe(1)
    expect(go).toHaveBeenCalledTimes(1)
  })

  it("StrictMode: vẫn chỉ một POST", async () => {
    const { result } = setup(issued(), { strict: true })
    await act(async () => {
      await Promise.all([result.current.start(61), result.current.start(61)])
    })
    expect(posts()).toBe(1)
    expect(go).toHaveBeenCalledTimes(1)
  })

  it("liên kết hỏng (không phải http/https): failed, không chuyển, mã đơn không bị coi là đã chuyển", async () => {
    go.mockImplementation(() => {
      throw new Error("Liên kết thanh toán không hợp lệ")
    })
    const { result } = setup(issued())
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.phase).toBe("failed")
    expect(result.current.retryable).toBe(true)
  })
})

describe("useStartPayment: PREPARING (D172)", () => {
  it("thử lại theo gợi ý retryAfterSeconds rồi chuyển cổng khi có liên kết", async () => {
    const { result } = setup((_req, nth) => (nth === 1 ? preparing(2) : issued()))
    act(() => {
      void result.current.start(61)
    })
    await advance(50)
    expect(posts()).toBe(1)
    expect(result.current.phase).toBe("preparing")
    await advance(1800)
    expect(posts()).toBe(1)
    await advance(300)
    expect(posts()).toBe(2)
    expect(go).toHaveBeenCalledTimes(1)
    expect(result.current.phase).toBe("redirecting")
  })

  it("retryAfterSeconds kẹp trong khoảng 1–5 giây", async () => {
    const low = setup((_req, nth) => (nth === 1 ? preparing(0) : issued()))
    act(() => {
      void low.result.current.start(61)
    })
    await advance(900)
    expect(posts()).toBe(1)
    await advance(300)
    expect(posts()).toBe(2)
    low.unmount()
    uninstall()

    const high = setup((_req, nth) => (nth === 1 ? preparing(30) : issued()))
    act(() => {
      void high.result.current.start(61)
    })
    await advance(4800)
    expect(posts()).toBe(1)
    await advance(400)
    expect(posts()).toBe(2)
  })

  it("PREPARING mãi: dừng trong 15 giây, timedOut, không chuyển cổng, không ghi mã đơn", async () => {
    const { result } = setup(preparing(2))
    act(() => {
      void result.current.start(61)
    })
    await advance(30_000)
    expect(result.current.phase).toBe("timedOut")
    expect(go).not.toHaveBeenCalled()
    expect(posts()).toBeGreaterThanOrEqual(5)
    expect(posts()).toBeLessThanOrEqual(8)
    const countAtStop = posts()
    await advance(30_000)
    expect(posts()).toBe(countAtStop)
    expect(sessionStorage.getItem(PENDING_ORDER_KEY)).toBeNull()
  })

  it("timedOut rồi start lại cùng đơn: gọi lại payment-link", async () => {
    const { result } = setup((_req, nth) => (nth <= 8 ? preparing(2) : issued()))
    act(() => {
      void result.current.start(61)
    })
    await advance(30_000)
    expect(result.current.phase).toBe("timedOut")
    const before = posts()
    await act(async () => {
      await result.current.start(61)
    })
    expect(posts()).toBe(before + 1)
  })
})

describe("useStartPayment: lỗi và retryable (D172)", () => {
  it.each([
    [404, "PAYMENT_NOT_FOUND", false],
    [409, "PAYMENT_NOT_ONLINE", false],
    [409, "PAYMENT_NOT_PENDING", false],
    [409, "PAYMENT_EXPIRED", false],
    [503, "PAYMENT_NOT_CONFIGURED", true],
    [429, "TOO_MANY_REQUESTS", true],
    [500, "INTERNAL_ERROR", true],
    [502, "BAD_GATEWAY", true],
    [400, "VALIDATION_ERROR", false],
  ] as const)("%i %s → failed, retryable = %s", async (status, code, retryable) => {
    const { result } = setup(failure(status, code))
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.phase).toBe("failed")
    expect(result.current.error?.code).toBe(code)
    expect(result.current.retryable).toBe(retryable)
    expect(go).not.toHaveBeenCalled()
    expect(sessionStorage.getItem(PENDING_ORDER_KEY)).toBeNull()
  })

  it("mạng và hết giờ: failed, retryable", async () => {
    const net = setup({ networkError: true })
    await act(async () => {
      await net.result.current.start(61)
    })
    expect(net.result.current.phase).toBe("failed")
    expect(net.result.current.retryable).toBe(true)
    expect(net.result.current.error?.kind).toBe("network")
    net.unmount()
    uninstall()

    const slow = setup({ timeout: true })
    await act(async () => {
      await slow.result.current.start(61)
    })
    expect(slow.result.current.retryable).toBe(true)
    expect(slow.result.current.error?.kind).toBe("timeout")
  })

  it("Thử lại (start cùng orderId): chỉ gọi payment-link, KHÔNG đặt đơn mới (SC-005)", async () => {
    const { result } = setup((_req, nth) => (nth === 1 ? failure(503, "PAYMENT_NOT_CONFIGURED") : issued()))
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.phase).toBe("failed")
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.phase).toBe("redirecting")
    expect(posts()).toBe(2)
    expect(mock.calls.filter((c) => c.url.includes("/order-service/orders"))).toHaveLength(0)
    expect(mock.calls.every((c) => c.url === LINK_URL)).toBe(true)
  })

  it("lỗi cũ được xóa khi thử lại", async () => {
    const { result } = setup((_req, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : issued()))
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.error).not.toBeNull()
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.error).toBeNull()
  })
})

describe("useStartPayment: bfcache và hủy gắn (D172)", () => {
  function pageshow(persisted: boolean) {
    const event = new Event("pageshow")
    Object.defineProperty(event, "persisted", { value: persisted })
    window.dispatchEvent(event)
  }

  it("pageshow persisted = true: redirecting về idle để khách thử lại", async () => {
    const { result } = setup(issued())
    await act(async () => {
      await result.current.start(61)
    })
    expect(result.current.phase).toBe("redirecting")
    act(() => pageshow(true))
    expect(result.current.phase).toBe("idle")
  })

  it("pageshow persisted = false: không đổi", async () => {
    const { result } = setup(issued())
    await act(async () => {
      await result.current.start(61)
    })
    act(() => pageshow(false))
    expect(result.current.phase).toBe("redirecting")
  })

  it("sau khi về idle, start lại được", async () => {
    const { result } = setup(issued())
    await act(async () => {
      await result.current.start(61)
    })
    act(() => pageshow(true))
    await act(async () => {
      await result.current.start(61)
    })
    expect(posts()).toBe(2)
    expect(go).toHaveBeenCalledTimes(2)
  })

  it("hủy gắn khi đang chờ PREPARING: không gửi thêm, không chuyển cổng", async () => {
    const { result, unmount } = setup(preparing(2))
    act(() => {
      void result.current.start(61)
    })
    await advance(100)
    expect(posts()).toBe(1)
    unmount()
    await advance(20_000)
    expect(posts()).toBe(1)
    expect(go).not.toHaveBeenCalled()
  })

  it("hủy gắn khi POST đang bay: phản hồi về sau không chuyển cổng", async () => {
    const { result, unmount } = setup(issued())
    mock = createMockAdapter([{ method: "POST", url: LINK_URL, respond: issued(), delayMs: 300 }])
    http.defaults.adapter = mock.adapter
    act(() => {
      void result.current.start(61)
    })
    unmount()
    await advance(1000)
    expect(go).not.toHaveBeenCalled()
  })

  it("gỡ bộ nghe pageshow khi hủy gắn", () => {
    const remove = vi.spyOn(window, "removeEventListener")
    const { unmount } = setup(issued())
    unmount()
    expect(remove.mock.calls.some(([name]) => name === "pageshow")).toBe(true)
  })
})

describe("useStartPayment: SC-009, liên kết không lọt ra ngoài (D170 mục 1)", () => {
  it("liên kết chỉ tới gatewayNavigator.go; không có trong bộ nhớ trình duyệt, bộ nhớ đệm, console, vị trí", async () => {
    const spies = (["log", "info", "warn", "error", "debug"] as const).map((m) => vi.spyOn(console, m).mockImplementation(() => {}))
    const { result } = setup(issued())
    await act(async () => {
      await result.current.start(61)
    })

    expect(go).toHaveBeenCalledTimes(1)
    expect(go.mock.calls[0]).toEqual([fakeUrl])

    const everywhere: Record<string, unknown> = {
      localStorage: Object.fromEntries(Object.entries(localStorage)),
      sessionStorage: Object.fromEntries(Object.entries(sessionStorage)),
      queryCache: client.getQueryCache().getAll().map((q) => ({ key: q.queryKey, state: q.state })),
      mutationCache: client.getMutationCache().getAll().map((m) => ({ key: m.options.mutationKey, state: m.state })),
      console: spies.map((s) => s.mock.calls),
      location: locationNow,
      historyState: window.history.state,
      hook: { phase: result.current.phase, error: result.current.error, retryable: result.current.retryable },
    }
    for (const [where, value] of Object.entries(everywhere)) {
      expect(JSON.stringify(value) ?? "", `token lọt vào ${where}`).not.toContain(token)
    }
    // Chỉ đúng một khóa trong bộ nhớ phiên: mã đơn.
    expect(Object.keys(sessionStorage)).toEqual([PENDING_ORDER_KEY])
    expect(locationNow?.pathname).toBe("/thanh-toan")
    expect(locationNow?.search).toBe("")
  })

  it("lỗi cũng không mang liên kết ra ngoài (lỗi do go ném)", async () => {
    go.mockImplementation(() => {
      throw new Error("Liên kết thanh toán không hợp lệ")
    })
    const { result } = setup(issued())
    await act(async () => {
      await result.current.start(61)
    })
    expect(JSON.stringify({ error: result.current.error?.message, phase: result.current.phase })).not.toContain(token)
  })
})
