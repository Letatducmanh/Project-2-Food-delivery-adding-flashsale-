import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook } from "@testing-library/react"
import type { ReactNode } from "react"
import { MemoryRouter } from "react-router"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { useLogin } from "@/features/auth/hooks/useLogin"
import {
  getAccessToken,
  getState,
  resetSessionStoreForTests,
  setSession,
  STORAGE_KEY,
} from "@/features/auth/session/sessionStore"
import { ApiError } from "@/lib/errors"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Scenario } from "@/test/mockAdapter"

const customer = { id: 1, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const merchant = { id: 2, email: "chu@example.com", fullName: "Chủ quán", roles: ["MERCHANT"] }

function loginOk(user: typeof customer): Scenario {
  return {
    method: "POST",
    url: "/auth/login",
    delayMs: 20,
    respond: { status: 200, data: { accessToken: "AT-1", refreshToken: "RT-1", tokenType: "Bearer", user } },
  }
}

let mock: MockAdapter
let uninstall: () => void

function setup(scenarios: Scenario[], state?: unknown) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[{ pathname: "/dang-nhap", state }]}>{children}</MemoryRouter>
    </QueryClientProvider>
  )
  return renderHook(() => useLogin(), { wrapper })
}

beforeEach(() => {
  resetSessionStoreForTests()
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
})

describe("useLogin", () => {
  it("hai lần gọi liên tiếp khi lệnh đầu chưa xong chỉ sinh MỘT yêu cầu POST /auth/login", async () => {
    const { result } = setup([loginOk(customer)])
    let first!: Promise<string>
    let second!: Promise<string>
    await act(async () => {
      first = result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
      second = result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
      await Promise.all([first, second])
    })
    expect(mock.count("POST", "/auth/login")).toBe(1)
    expect(await first).toBe(await second)
  })

  it("sau khi xong, một lần gửi mới được phép (khóa chỉ giữ trong lúc đang chạy)", async () => {
    const { result } = setup([loginOk(customer)])
    await act(async () => {
      await result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
    })
    await act(async () => {
      await result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
    })
    expect(mock.count("POST", "/auth/login")).toBe(2)
  })

  it("thành công: gọi setSession và trả về đích từ resolveAfterLogin (khu mặc định khi không có from)", async () => {
    const { result } = setup([loginOk(merchant)])
    let destination = ""
    await act(async () => {
      destination = await result.current.submit({ email: "chu@example.com", password: "Matkhau1" })
    })
    expect(destination).toBe("/nha-hang/don-hang")
    expect(getState().status).toBe("authenticated")
    expect(getState().user?.fullName).toBe("Chủ quán")
    expect(getAccessToken()).toBe("AT-1")
    const stored = localStorage.getItem(STORAGE_KEY) ?? ""
    expect(stored).toContain("RT-1")
    expect(stored).not.toContain("AT-1") // access token không bao giờ vào localStorage
    expect(stored).not.toContain("Matkhau1") // mật khẩu không bao giờ được lưu
  })

  it("quay lại trang đang dở (from) khi an toàn và đủ vai trò", async () => {
    const { result } = setup([loginOk(merchant)], {
      from: { pathname: "/nha-hang/ho-so", search: "?a=1", hash: "" },
    })
    let destination = ""
    await act(async () => {
      destination = await result.current.submit({ email: "chu@example.com", password: "Matkhau1" })
    })
    expect(destination).toBe("/nha-hang/ho-so?a=1")
  })

  it("from không đủ vai trò hoặc ngoài tên miền → khu mặc định", async () => {
    const wrongRole = setup([loginOk(customer)], { from: { pathname: "/quan-tri/tong-quan", search: "", hash: "" } })
    let destination = ""
    await act(async () => {
      destination = await wrongRole.result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
    })
    expect(destination).toBe("/")
  })

  it("401 INVALID_CREDENTIALS: KHÔNG gọi /auth/refresh và không đụng phiên hiện có", async () => {
    const { result } = setup([
      {
        method: "POST",
        url: "/auth/login",
        respond: { status: 401, data: { code: "INVALID_CREDENTIALS", message: "Email hoặc mật khẩu không đúng" } },
      },
      { method: "POST", url: "/auth/refresh", respond: { status: 200, data: { accessToken: "AT-new" } } },
    ])
    // Phiên đang có từ trước.
    setSession({ accessToken: "AT-old", refreshToken: "RT-old", user: customer })

    let error: unknown
    await act(async () => {
      try {
        await result.current.submit({ email: "khach@example.com", password: "sai" })
      } catch (e) {
        error = e
      }
    })
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).code).toBe("INVALID_CREDENTIALS")
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
    expect(getState().status).toBe("authenticated")
    expect(getAccessToken()).toBe("AT-old")
    expect(localStorage.getItem(STORAGE_KEY)).toContain("RT-old")
  })

  it("yêu cầu đăng nhập không gắn Authorization dù đang có token", async () => {
    const { result } = setup([loginOk(customer)])
    setSession({ accessToken: "AT-old", refreshToken: "RT-old", user: customer })
    await act(async () => {
      await result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
    })
    expect(mock.calls[0]?.authorization).toBeNull()
  })

  it("lỗi mạng: ném ApiError và cho phép gửi lại", async () => {
    let n = 0
    const { result } = setup([
      {
        method: "POST",
        url: "/auth/login",
        respond: () => (++n === 1 ? { networkError: true } : { status: 200, data: { accessToken: "AT", refreshToken: "RT", user: customer } }),
      },
    ])
    await act(async () => {
      await expect(result.current.submit({ email: "khach@example.com", password: "Matkhau1" })).rejects.toMatchObject({ kind: "network" })
    })
    await act(async () => {
      await result.current.submit({ email: "khach@example.com", password: "Matkhau1" })
    })
    expect(mock.count("POST", "/auth/login")).toBe(2)
    expect(getState().status).toBe("authenticated")
  })
})
