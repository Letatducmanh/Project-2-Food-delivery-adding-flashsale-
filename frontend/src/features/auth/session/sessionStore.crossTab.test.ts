import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { decideAccess } from "@/app/guards/decideAccess"
import { http } from "@/lib/http"
import { createMockAdapter } from "@/test/mockAdapter"
import {
  getAccessToken,
  getState,
  logout,
  releaseCrossTabLogout,
  resetSessionStoreForTests,
  setSession,
  STORAGE_KEY,
} from "@/features/auth/session/sessionStore"

const USER = { id: 7, email: "khach@example.com", fullName: "Khách Thử", roles: ["CUSTOMER"] }
const RECORD = JSON.stringify({ v: 1, refreshToken: "RT", user: USER })

function fireStorage(init: StorageEventInit) {
  window.dispatchEvent(new StorageEvent("storage", init))
}

beforeEach(() => {
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: USER })
})
afterEach(() => resetSessionStoreForTests())

describe("đồng bộ giữa các tab (sự kiện storage)", () => {
  it("tab khác XÓA bản ghi → tab này về anonymous, bỏ access token bộ nhớ", () => {
    expect(getState().status).toBe("authenticated")
    localStorage.removeItem(STORAGE_KEY)
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    expect(getState().status).toBe("anonymous")
    expect(getState().user).toBeNull()
    expect(getAccessToken()).toBeNull()
  })

  it("tab khác xóa toàn bộ localStorage (key = null) cũng về anonymous", () => {
    localStorage.clear()
    fireStorage({ key: null })
    expect(getState().status).toBe("anonymous")
    expect(getAccessToken()).toBeNull()
  })

  it("sự kiện của khóa KHÁC bị bỏ qua", () => {
    fireStorage({ key: "khoa.khac", oldValue: "a", newValue: null })
    expect(getState().status).toBe("authenticated")
    expect(getAccessToken()).toBe("AT")
  })

  it("sự kiện thêm/đổi bản ghi (newValue có giá trị) không đổi gì ở tab này", () => {
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: RECORD.replace("RT", "RT-2") })
    expect(getState().status).toBe("authenticated")
    expect(getAccessToken()).toBe("AT")
  })

  it("tab này đang anonymous: tab khác đăng nhập (newValue có giá trị) KHÔNG tự đăng nhập tab này", () => {
    localStorage.removeItem(STORAGE_KEY)
    fireStorage({ key: STORAGE_KEY, newValue: null })
    expect(getState().status).toBe("anonymous")
    fireStorage({ key: STORAGE_KEY, oldValue: null, newValue: RECORD })
    expect(getState().status).toBe("anonymous")
    expect(getAccessToken()).toBeNull()
  })

  it("sau khi bị đồng bộ về anonymous không đặt thông báo hết hạn (đây là đăng xuất hoặc xóa ở tab khác)", () => {
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    expect(getState().notice).toBeNull()
  })
})

describe("tab khác xóa bản ghi: xử lý như loggingOut (không đặt from)", () => {
  const nextTick = () => new Promise<void>((resolve) => setTimeout(resolve, 0))

  it("ngay sau khi nhận sự kiện, loggingOut bật nên RequireAuth chuyển đăng nhập KHÔNG kèm from", () => {
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    const state = getState()
    expect(state.status).toBe("anonymous")
    expect(state.loggingOut).toBe(true)
    expect(decideAccess({ status: state.status, roles: [], requiredRole: "MERCHANT", loggingOut: state.loggingOut })).toEqual({
      action: "login",
      keepFrom: false,
    })
  })

  it("cờ KHÔNG tắt ngay sau một macrotask (React Router cần thêm thời gian để chuyển trang)", async () => {
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    await nextTick()
    expect(getState().loggingOut).toBe(true)
  })

  it("releaseCrossTabLogout() (gọi khi trang đăng nhập đã hiện) tắt cờ: lần chặn sau đó lại kèm from", () => {
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    releaseCrossTabLogout()
    const state = getState()
    expect(state.loggingOut).toBe(false)
    expect(decideAccess({ status: state.status, roles: [], requiredRole: "MERCHANT", loggingOut: state.loggingOut })).toEqual({
      action: "login",
      keepFrom: true,
    })
  })

  it("dự phòng: tự tắt sau 5 giây nếu tab không ở khu cần đăng nhập (không có trang đăng nhập nào hiện)", () => {
    vi.useFakeTimers()
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    vi.advanceTimersByTime(4999)
    expect(getState().loggingOut).toBe(true)
    vi.advanceTimersByTime(2)
    expect(getState().loggingOut).toBe(false)
  })

  it("releaseCrossTabLogout() không tắt cờ của một lần đăng xuất chủ động đang chạy (do logout() quản)", () => {
    http.defaults.adapter = createMockAdapter([{ method: "POST", url: "/auth/logout", delayMs: 30, respond: { status: 204 } }]).adapter
    setSession({ accessToken: "AT-9", refreshToken: "RT-9", user: USER })
    void logout()
    expect(getState().loggingOut).toBe(true)
    releaseCrossTabLogout()
    expect(getState().loggingOut).toBe(true)
  })

  it("xóa toàn bộ localStorage (key = null) cũng không đặt from", () => {
    localStorage.clear()
    fireStorage({ key: null })
    expect(getState().loggingOut).toBe(true)
  })

  it("đã là anonymous thì không bật cờ; sự kiện khóa khác hoặc thêm/đổi bản ghi cũng không bật", () => {
    fireStorage({ key: "khoa.khac", oldValue: "a", newValue: null })
    expect(getState().loggingOut).toBe(false)
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: RECORD.replace("RT", "RT-2") })
    expect(getState().loggingOut).toBe(false)
    resetSessionStoreForTests()
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    expect(getState().loggingOut).toBe(false)
  })

  it("đăng nhập mới trước khi cờ tự tắt: phiên mới không bị đụng, cờ tắt", async () => {
    fireStorage({ key: STORAGE_KEY, oldValue: RECORD, newValue: null })
    setSession({ accessToken: "AT-2", refreshToken: "RT-2", user: USER })
    expect(getState().loggingOut).toBe(false)
    await nextTick()
    expect(getState().status).toBe("authenticated")
    expect(getState().loggingOut).toBe(false)
  })

})
