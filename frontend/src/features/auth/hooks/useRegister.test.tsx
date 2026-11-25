import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { useRegister } from "@/features/auth/hooks/useRegister"
import { getAccessToken, getState, resetSessionStoreForTests, STORAGE_KEY } from "@/features/auth/session/sessionStore"
import { ApiError } from "@/lib/errors"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Scenario } from "@/test/mockAdapter"

const VALUES = { fullName: "  Nguyễn Văn A ", email: "  Khach@Example.com ", phone: "0901 234 567", password: "matkhau123" }

function created(path: string): Scenario {
  return {
    method: "POST",
    url: path,
    delayMs: 20,
    respond: { status: 201, data: { id: 42, email: "khach@example.com", fullName: "Nguyễn Văn A", roles: ["CUSTOMER"] } },
  }
}

let mock: MockAdapter
let uninstall: () => void

function setup(scenarios: Scenario[]) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
  return renderHook(() => useRegister("customer"), { wrapper })
}

beforeEach(() => resetSessionStoreForTests())
afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
})

describe("useRegister('customer')", () => {
  it("gọi POST /api/identity-service/auth/register/customer với payload đã chuẩn hóa, không có trường vai trò", async () => {
    const { result } = setup([created("/auth/register/customer")])
    await act(async () => {
      await result.current.submit(VALUES)
    })
    expect(mock.calls).toHaveLength(1)
    expect(mock.calls[0]?.method).toBe("POST")
    expect(mock.calls[0]?.url).toBe("/api/identity-service/auth/register/customer")
    expect(mock.calls[0]?.body).toEqual({
      fullName: "Nguyễn Văn A",
      email: "Khach@Example.com",
      phone: "0901234567",
      password: "matkhau123",
    })
    expect(mock.calls[0]?.authorization).toBeNull()
  })

  it("hai lần gọi liên tiếp khi đang gửi chỉ sinh MỘT yêu cầu", async () => {
    const { result } = setup([created("/auth/register/customer")])
    let first!: Promise<{ email: string }>
    let second!: Promise<{ email: string }>
    await act(async () => {
      first = result.current.submit(VALUES)
      second = result.current.submit(VALUES)
      await Promise.all([first, second])
    })
    expect(mock.count("POST", "/auth/register/customer")).toBe(1)
    expect(await first).toEqual(await second)
  })

  it("thành công KHÔNG gọi setSession (không đăng nhập thay) và trả { email } đã chuẩn hóa", async () => {
    const { result } = setup([created("/auth/register/customer")])
    let value: { email: string } | undefined
    await act(async () => {
      value = await result.current.submit(VALUES)
    })
    expect(value).toEqual({ email: "Khach@Example.com" })
    expect(getState().status).toBe("anonymous")
    expect(getState().user).toBeNull()
    expect(getAccessToken()).toBeNull()
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
  })

  it("409 CONFLICT với hai phần tử errors[] trả cả hai lỗi theo ô", async () => {
    const { result } = setup([
      {
        method: "POST",
        url: "/auth/register/customer",
        respond: {
          status: 409,
          data: {
            code: "CONFLICT",
            message: "Dữ liệu đã tồn tại",
            errors: [
              { field: "email", message: "Email đã được dùng" },
              { field: "phone", message: "Số điện thoại đã được dùng" },
            ],
          },
        },
      },
    ])
    let error: unknown
    await act(async () => {
      try {
        await result.current.submit(VALUES)
      } catch (e) {
        error = e
      }
    })
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(409)
    expect((error as ApiError).fieldErrors).toEqual({
      email: "Email đã được dùng",
      phone: "Số điện thoại đã được dùng",
    })
    expect(getState().status).toBe("anonymous")
  })

  it("sau lỗi cho phép gửi lại (khóa chỉ giữ trong lúc đang chạy)", async () => {
    let n = 0
    const { result } = setup([
      {
        method: "POST",
        url: "/auth/register/customer",
        respond: () =>
          ++n === 1
            ? { status: 503, data: { code: "SERVICE_UNAVAILABLE", traceId: "t" } }
            : { status: 201, data: { id: 1, email: "khach@example.com", fullName: "A", roles: ["CUSTOMER"] } },
      },
    ])
    await act(async () => {
      await expect(result.current.submit(VALUES)).rejects.toMatchObject({ status: 503 })
    })
    await act(async () => {
      await result.current.submit(VALUES)
    })
    expect(mock.count("POST", "/auth/register/customer")).toBe(2)
  })
})
