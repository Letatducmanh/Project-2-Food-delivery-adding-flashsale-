import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { decideAccess } from "@/app/guards/decideAccess"
import { postLogoutDestination } from "@/features/auth/redirect"
import {
  expire,
  getAccessToken,
  getState,
  logout,
  refreshOnce,
  resetSessionStoreForTests,
  restoreSession,
  setSession,
  STORAGE_KEY,
} from "@/features/auth/session/sessionStore"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

const USER = { id: 7, email: "khach@example.com", fullName: "Khách Thử", roles: ["CUSTOMER"] }
const NOT_CONFIRMED =
  "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng"

const LOGOUT_204: Scenario = { method: "POST", url: "/auth/logout", delayMs: 30, respond: { status: 204 } }

let mock: MockAdapter
let uninstall: () => void

function setup(scenarios: Scenario[], signedIn = true) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken, refresh: refreshOnce, expire })
  if (signedIn) setSession({ accessToken: "AT-OLD", refreshToken: "RT-1", user: USER })
}

const logoutCalls = () => mock.calls.filter((c) => c.url.endsWith("/auth/logout"))

beforeEach(() => resetSessionStoreForTests())
afterEach(() => {
  uninstall?.()
  resetSessionStoreForTests()
})

describe("logout: xóa phiên ở máy TRƯỚC khi gọi máy chủ", () => {
  it("bấm là xóa ngay bản ghi và token bộ nhớ, anonymous, loggingOut bật; lệnh nền chưa xong", async () => {
    setup([LOGOUT_204])
    const promise = logout()
    // đồng bộ ngay sau khi bấm:
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
    expect(getAccessToken()).toBeNull()
    expect(getState().status).toBe("anonymous")
    expect(getState().user).toBeNull()
    expect(getState().loggingOut).toBe(true)
    await promise
    expect(getState().loggingOut).toBe(false)
    expect(getState().status).toBe("anonymous")
  })

  it("lệnh dùng token và refresh token ĐÃ CHỤP trước khi xóa", async () => {
    setup([LOGOUT_204])
    await logout()
    const calls = logoutCalls()
    expect(calls).toHaveLength(1)
    expect(calls[0]?.authorization).toBe("Bearer AT-OLD")
    expect(calls[0]?.body).toEqual({ refreshToken: "RT-1" })
  })

  it("204 → không có thông báo", async () => {
    setup([LOGOUT_204])
    await logout()
    expect(getState().notice).toBeNull()
  })

  it("gọi logout() hai lần liên tiếp chỉ sinh MỘT yêu cầu (cờ loggingOut)", async () => {
    setup([LOGOUT_204])
    const first = logout()
    const second = logout()
    await Promise.all([first, second])
    expect(mock.count("POST", "/auth/logout")).toBe(1)
  })

  it("chưa đăng nhập: không gọi máy chủ, không kẹt cờ", async () => {
    setup([LOGOUT_204], false)
    await logout()
    expect(mock.calls).toHaveLength(0)
    expect(getState().loggingOut).toBe(false)
    expect(getState().notice).toBeNull()
  })
})

describe("cờ loggingOut", () => {
  it("bật từ lúc bấm tới khi lệnh nền xong rồi tắt", async () => {
    setup([LOGOUT_204])
    expect(getState().loggingOut).toBe(false)
    const promise = logout()
    expect(getState().loggingOut).toBe(true)
    await promise
    expect(getState().loggingOut).toBe(false)
  })

  it("tắt ngay khi setSession (đăng nhập mới) trong lúc lệnh nền chưa xong; phiên mới không bị đụng", async () => {
    setup([LOGOUT_204])
    const promise = logout()
    expect(getState().loggingOut).toBe(true)
    setSession({ accessToken: "AT-NEW", refreshToken: "RT-2", user: { ...USER, id: 8 } })
    expect(getState().loggingOut).toBe(false)
    await promise
    expect(getState().status).toBe("authenticated")
    expect(getState().user?.id).toBe(8)
    expect(getAccessToken()).toBe("AT-NEW")
    expect(getState().loggingOut).toBe(false)
  })

  it("lệnh nền cũ kết thúc không tắt cờ của lần đăng xuất MỚI hơn", async () => {
    setup([{ ...LOGOUT_204, delayMs: 40 }])
    const first = logout()
    setSession({ accessToken: "AT-2", refreshToken: "RT-2", user: USER })
    const second = logout() // lần đăng xuất mới, cờ bật lại
    expect(getState().loggingOut).toBe(true)
    await first
    expect(getState().loggingOut).toBe(true) // first xong nhưng second còn chạy
    await second
    expect(getState().loggingOut).toBe(false)
    expect(mock.count("POST", "/auth/logout")).toBe(2)
  })

  it("trong lúc loggingOut bật, decideAccess với anonymous trả login KHÔNG kèm from (cờ thật của kho phiên)", async () => {
    setup([LOGOUT_204])
    const promise = logout()
    const during = getState()
    expect(decideAccess({ status: during.status, roles: during.user?.roles ?? [], requiredRole: "MERCHANT", loggingOut: during.loggingOut })).toEqual({
      action: "login",
      keepFrom: false,
    })
    await promise
    const after = getState()
    expect(decideAccess({ status: after.status, roles: [], requiredRole: "MERCHANT", loggingOut: after.loggingOut })).toEqual({
      action: "login",
      keepFrom: true,
    })
  })
})

describe("401 UNAUTHENTICATED khi đăng xuất: làm mới bằng refresh token đã chụp rồi gửi lại ĐÚNG MỘT lần", () => {
  it("làm mới OK → gửi lại một lần với token mới, không thông báo, không đưa token mới vào bộ nhớ", async () => {
    setup([
      {
        method: "POST",
        url: "/auth/logout",
        respond: (request) =>
          request.authorization === "Bearer AT-REFRESHED" ? { status: 204 } : { status: 401, data: { code: "UNAUTHENTICATED" } },
      },
      { method: "POST", url: "/auth/refresh", respond: { status: 200, data: { accessToken: "AT-REFRESHED" } } },
    ])
    await logout()
    expect(mock.calls.map((c) => `${c.method} ${c.url.split("/auth/")[1]}`)).toEqual(["POST logout", "POST refresh", "POST logout"])
    expect(mock.calls[1]?.body).toEqual({ refreshToken: "RT-1" })
    expect(mock.calls[2]?.authorization).toBe("Bearer AT-REFRESHED")
    expect(getState().notice).toBeNull()
    expect(getAccessToken()).toBeNull()
    expect(getState().status).toBe("anonymous")
  })

  it("làm mới bị từ chối (401 INVALID_REFRESH_TOKEN) → thông báo chưa xác nhận, phiên ở máy vẫn xóa, không thử thêm", async () => {
    setup([
      { method: "POST", url: "/auth/logout", respond: { status: 401, data: { code: "UNAUTHENTICATED" } } },
      { method: "POST", url: "/auth/refresh", respond: { status: 401, data: { code: "INVALID_REFRESH_TOKEN" } } },
    ])
    await logout()
    expect(mock.count("POST", "/auth/logout")).toBe(1)
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    expect(getState().notice?.text).toBe(NOT_CONFIRMED)
    expect(getState().status).toBe("anonymous")
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
  })

  it("thử lại vẫn 401 → thông báo chưa xác nhận, KHÔNG thử lần ba", async () => {
    setup([
      { method: "POST", url: "/auth/logout", respond: { status: 401, data: { code: "UNAUTHENTICATED" } } },
      { method: "POST", url: "/auth/refresh", respond: { status: 200, data: { accessToken: "AT-REFRESHED" } } },
    ])
    await logout()
    expect(mock.count("POST", "/auth/logout")).toBe(2)
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    expect(getState().notice?.text).toBe(NOT_CONFIRMED)
  })

  it("không có access token (khôi phục thất bại do mạng rồi đăng xuất): làm mới bằng bản ghi đã giữ rồi gọi đăng xuất", async () => {
    setup(
      [
        { method: "POST", url: "/auth/refresh", respond: (_r, nth) => (nth === 1 ? { networkError: true } : { status: 200, data: { accessToken: "AT-2" } }) },
        { method: "POST", url: "/auth/logout", respond: { status: 204 } },
      ],
      false
    )
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ v: 1, refreshToken: "RT-1", user: USER }))
    await restoreSession()
    expect(getState().status).toBe("restore-failed")
    await logout()
    expect(getState().status).toBe("anonymous")
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
    const last = logoutCalls().at(-1)
    expect(last?.authorization).toBe("Bearer AT-2")
    expect(last?.body).toEqual({ refreshToken: "RT-1" })
    expect(getState().notice).toBeNull()
  })
})

describe("mọi kết quả khác → vẫn xóa phiên ở máy và báo rõ chưa xác nhận được với máy chủ", () => {
  const CASES: Array<[string, Reply]> = [
    ["mất mạng", { networkError: true }],
    ["quá hạn (timeout)", { timeout: true }],
    ["400 INVALID_REFRESH_TOKEN", { status: 400, data: { code: "INVALID_REFRESH_TOKEN" } }],
    ["503", { status: 503, data: { code: "SERVICE_UNAVAILABLE" } }],
    ["500", { status: 500 }],
  ]
  for (const [name, reply] of CASES) {
    it(`${name}: notice đúng câu, phiên đã xóa, cờ tắt, không có token trong thông báo`, async () => {
      setup([{ method: "POST", url: "/auth/logout", respond: reply }])
      await logout()
      expect(getState().notice?.text).toBe(NOT_CONFIRMED)
      expect(getState().status).toBe("anonymous")
      expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
      expect(getAccessToken()).toBeNull()
      expect(getState().loggingOut).toBe(false)
      expect(getState().notice?.text).not.toMatch(/AT-OLD|RT-1|Bearer/)
      expect(mock.count("POST", "/auth/refresh")).toBe(0)
    })
  }
})

describe("điểm đến sau đăng xuất (postLogoutDestination)", () => {
  it("/ → ở lại /; khu cần đăng nhập → /dang-nhap (không kèm from)", () => {
    expect(postLogoutDestination("/")).toBe("/")
    expect(postLogoutDestination("/nha-hang/ho-so")).toBe("/dang-nhap")
    expect(postLogoutDestination("/quan-tri/tong-quan")).toBe("/dang-nhap")
  })
})
