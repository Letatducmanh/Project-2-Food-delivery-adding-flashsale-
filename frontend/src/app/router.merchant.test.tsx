import { act, render, screen } from "@testing-library/react"
import { RouterProvider } from "react-router"
import { afterEach, describe, expect, it } from "vitest"
import { Providers } from "@/app/providers"
import { router } from "@/app/router"
import { resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { http } from "@/lib/http"
import { failure } from "@/test/merchantHarness"
import { createMockAdapter } from "@/test/mockAdapter"

afterEach(resetSessionStoreForTests)

// 017: đường thật của khu chủ quán trong router của ứng dụng.
describe("router: khu chủ quán", () => {
  it("/nha-hang chuyển (replace) sang /nha-hang/don-hang; /nha-hang/don-hang/:id là trang chi tiết", async () => {
    http.defaults.adapter = createMockAdapter([{ method: "GET", url: /./, respond: failure(404, "RESTAURANT_NOT_FOUND") }]).adapter
    setSession({ accessToken: "AT", refreshToken: "RT", user: { id: 42, email: "quan@example.com", fullName: "Chủ quán", roles: ["MERCHANT"] } })
    render(
      <Providers>
        <RouterProvider router={router} />
      </Providers>
    )
    await act(() => router.navigate("/nha-hang"))
    expect(router.state.location.pathname).toBe("/nha-hang/don-hang")
    expect(router.state.historyAction).toBe("REPLACE")
    expect(await screen.findByRole("heading", { name: "Đơn hàng", level: 1 })).toBeTruthy()

    await act(() => router.navigate("/nha-hang/don-hang/abc"))
    expect(await screen.findByText("Không tìm thấy đơn này trong quán của bạn.")).toBeTruthy()

    for (const [path, title] of [
      ["/nha-hang/mon-an", "Món ăn"],
      ["/nha-hang/mon-an/them", "Thêm món"],
      ["/nha-hang/mon-an/31/sua", "Sửa món"],
      ["/nha-hang/ho-so", "Khai hồ sơ quán"],
    ]) {
      await act(() => router.navigate(path))
      expect(await screen.findByRole("heading", { name: title, level: 1 })).toBeTruthy()
    }
    // Dựng cả ứng dụng: máy đang bận thì quá 5 giây mặc định.
  }, 20_000)
})
