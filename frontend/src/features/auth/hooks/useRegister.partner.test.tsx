import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { useRegister } from "@/features/auth/hooks/useRegister"
import { getAccessToken, getState, resetSessionStoreForTests, STORAGE_KEY } from "@/features/auth/session/sessionStore"
import { ApiError } from "@/lib/errors"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Scenario } from "@/test/mockAdapter"

const VALUES = { fullName: " Trần Văn Chủ ", email: " Chu@Example.com ", phone: "0900.000.102", password: "matkhau123" }

const MERCHANT_CREATED: Scenario = {
  method: "POST",
  url: "/auth/register/merchant",
  respond: { status: 201, data: { id: 7, email: "chu@example.com", fullName: "Trần Văn Chủ", roles: ["MERCHANT"] } },
}

let mock: MockAdapter
let uninstall: () => void

function setup(scenarios: Scenario[]) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
  return renderHook(() => useRegister("partner"), { wrapper })
}

beforeEach(() => resetSessionStoreForTests())
afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
})

describe("useRegister('partner')", () => {
  it("gọi POST /api/identity-service/auth/register/merchant, KHÔNG phải customer", async () => {
    const { result } = setup([MERCHANT_CREATED, { method: "POST", url: "/auth/register/customer", respond: { status: 500 } }])
    await act(async () => {
      await result.current.submit(VALUES)
    })
    expect(mock.calls).toHaveLength(1)
    expect(mock.calls[0]?.url).toBe("/api/identity-service/auth/register/merchant")
    expect(mock.count("POST", "/auth/register/customer")).toBe(0)
  })

  it("payload đã chuẩn hóa và KHÔNG có trường vai trò", async () => {
    const { result } = setup([MERCHANT_CREATED])
    await act(async () => {
      await result.current.submit(VALUES)
    })
    const body = mock.calls[0]?.body as Record<string, unknown>
    expect(body).toEqual({
      fullName: "Trần Văn Chủ",
      email: "Chu@Example.com",
      phone: "0900000102",
      password: "matkhau123",
    })
    expect(body).not.toHaveProperty("role")
    expect(body).not.toHaveProperty("roles")
  })

  it("thành công không đăng nhập thay và trả { email }", async () => {
    const { result } = setup([MERCHANT_CREATED])
    let value: { email: string } | undefined
    await act(async () => {
      value = await result.current.submit(VALUES)
    })
    expect(value).toEqual({ email: "Chu@Example.com" })
    expect(getState().status).toBe("anonymous")
    expect(getState().user).toBeNull()
    expect(getAccessToken()).toBeNull()
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
  })

  it("hai lần gọi liên tiếp chỉ một yêu cầu; 409 trả lỗi theo ô như khách hàng", async () => {
    const { result } = setup([
      {
        method: "POST",
        url: "/auth/register/merchant",
        delayMs: 20,
        respond: {
          status: 409,
          data: { code: "CONFLICT", errors: [{ field: "email", message: "Email đã được dùng" }] },
        },
      },
    ])
    let a!: Promise<unknown>
    let b!: Promise<unknown>
    await act(async () => {
      a = result.current.submit(VALUES).catch((e: unknown) => e)
      b = result.current.submit(VALUES).catch((e: unknown) => e)
      await Promise.all([a, b])
    })
    expect(mock.count("POST", "/auth/register/merchant")).toBe(1)
    const error = (await a) as ApiError
    expect(error).toBeInstanceOf(ApiError)
    expect(error.fieldErrors).toEqual({ email: "Email đã được dùng" })
  })
})
