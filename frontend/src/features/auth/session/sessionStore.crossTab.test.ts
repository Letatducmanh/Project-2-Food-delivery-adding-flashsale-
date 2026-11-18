import { afterEach, beforeEach, describe, expect, it } from "vitest"
import {
  getAccessToken,
  getState,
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
