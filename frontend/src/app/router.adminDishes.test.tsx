import { act, render, screen } from "@testing-library/react"
import { RouterProvider } from "react-router"
import { afterEach, expect, it } from "vitest"
import { Providers } from "@/app/providers"
import { router } from "@/app/router"
import { resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { http } from "@/lib/http"
import { adminDish } from "@/test/adminData"
import { createAdminServer } from "@/test/adminServer"
import { failure } from "@/test/merchantHarness"
import { createMockAdapter } from "@/test/mockAdapter"

afterEach(resetSessionStoreForTests)

// 018: hai đường thật của khu "Món ăn" trong router của ứng dụng.
it.each([
  ["ADMIN", true],
  ["MERCHANT", false],
])("%s mở danh sách và chi tiết món: %s", async (role, allowed) => {
  setSession({ accessToken: "AT", refreshToken: "RT", user: { id: 1, email: "a@example.com", fullName: "Người dùng thử", roles: [role] } })
  const server = createAdminServer([], [adminDish(31)])
  const mock = createMockAdapter([{ method: "GET", url: /./, respond: ({ method, url, body }) => server.handle(method, url, {}, body) ?? failure(404, "NOT_FOUND") }])
  http.defaults.adapter = mock.adapter
  await act(() => router.navigate("/quan-tri/mon-an"))
  render(
    <Providers>
      <RouterProvider router={router} />
    </Providers>
  )
  if (allowed) expect(await screen.findByRole("heading", { name: "Món ăn", level: 1 })).toBeTruthy()
  await act(() => router.navigate("/quan-tri/mon-an/31"))
  if (allowed) expect(await screen.findByRole("heading", { name: "Món 31", level: 1 })).toBeTruthy()
  else expect(mock.calls.filter((call) => call.url.includes("/admin/"))).toEqual([])
}, 20_000)
