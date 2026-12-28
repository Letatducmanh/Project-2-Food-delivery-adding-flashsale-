import { act, render, screen } from "@testing-library/react"
import { RouterProvider } from "react-router"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { Providers } from "@/app/providers"
import { router } from "@/app/router"
import { resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { http } from "@/lib/http"
import { newProfile } from "@/test/adminHarness"
import { createAdminServer } from "@/test/adminServer"
import { failure } from "@/test/merchantHarness"
import { createMockAdapter } from "@/test/mockAdapter"

const signIn = (role: string) =>
  setSession({ accessToken: "AT", refreshToken: "RT", user: { id: 1, email: "a@example.com", fullName: "Người dùng thử", roles: [role] } })

let calls: string[]
beforeEach(() => {
  const server = createAdminServer([newProfile(7)])
  const mock = createMockAdapter([
    { method: "GET", url: /./, respond: ({ method, url, body }) => server.handle(method, url, {}, body) ?? failure(404, "RESTAURANT_NOT_FOUND") },
  ])
  calls = []
  http.defaults.adapter = (config) => {
    calls.push(config.url ?? "")
    return mock.adapter(config)
  }
})
afterEach(resetSessionStoreForTests)

async function open(path: string) {
  await act(() => router.navigate(path))
}

// 018: đường thật của khu quản trị trong router của ứng dụng.
describe("router: khu quản trị", () => {
  it("quản trị viên: hai đường cũ chuyển (replace) sang nhà hàng, chi tiết mở được, đăng nhập tới đúng khu", async () => {
    signIn("ADMIN")
    render(
      <Providers>
        <RouterProvider router={router} />
      </Providers>
    )
    for (const path of ["/quan-tri", "/quan-tri/tong-quan"]) {
      await open(path)
      expect(router.state.location.pathname).toBe("/quan-tri/nha-hang")
      expect(router.state.historyAction).toBe("REPLACE")
      expect(await screen.findByRole("heading", { name: "Nhà hàng", level: 1 })).toBeTruthy()
      await open("/")
    }
    await open("/dang-nhap")
    expect(router.state.location.pathname).toBe("/quan-tri/nha-hang")
    await open("/quan-tri/nha-hang/7")
    expect(await screen.findByRole("heading", { name: "Quán 7", level: 1 })).toBeTruthy()
  }, 20_000)

  it.each(["CUSTOMER", "MERCHANT"])("%s: không vào được, không gọi API quản trị", async (role) => {
    signIn(role)
    render(
      <Providers>
        <RouterProvider router={router} />
      </Providers>
    )
    for (const path of ["/quan-tri/nha-hang", "/quan-tri/nha-hang/7"]) {
      await open(path)
      expect(router.state.location.pathname).toBe(path)
      expect(screen.queryByRole("navigation", { name: "Khu quản trị" })).toBeNull()
      expect(screen.queryByText("Quán 7")).toBeNull()
    }
    expect(calls.filter((url) => url.includes("/admin/"))).toEqual([])
  }, 20_000)

  it("chưa đăng nhập: tới trang đăng nhập", async () => {
    await open("/")
    render(
      <Providers>
        <RouterProvider router={router} />
      </Providers>
    )
    await open("/quan-tri/nha-hang")
    expect(router.state.location.pathname).toBe("/dang-nhap")
  }, 20_000)
})
