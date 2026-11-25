import { afterEach, beforeEach, describe, expect, it } from "vitest"
import {
  expire,
  getAccessToken,
  getState,
  readStoredRecord,
  resetSessionStoreForTests,
  restoreSession,
  retryRestore,
  STORAGE_KEY,
} from "@/features/auth/session/sessionStore"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

const USER = { id: 7, email: "khach@example.com", fullName: "Khách Thử", roles: ["CUSTOMER"] }
const RECORD = { v: 1, refreshToken: "RT-ABC", user: USER }

const EXPIRED = "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
const LOCKED = "Tài khoản đã bị khóa"

let mock: MockAdapter
let uninstall: () => void

function setup(respond: Scenario["respond"]) {
  mock = createMockAdapter([{ method: "POST", url: "/auth/refresh", respond }])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken, refresh: async () => "", expire })
}

function store(record: unknown = RECORD) {
  localStorage.setItem(STORAGE_KEY, typeof record === "string" ? record : JSON.stringify(record))
}

const OK: Reply = { status: 200, data: { accessToken: "AT-NEW", tokenType: "Bearer", expiresIn: 900 } }

beforeEach(() => resetSessionStoreForTests())
afterEach(() => {
  uninstall?.()
  resetSessionStoreForTests()
})

describe("restoreSession: có bản ghi hợp lệ", () => {
  it("restoring rồi authenticated; access token chỉ trong bộ nhớ; gọi /auth/refresh bằng refresh token đã lưu, không kèm Authorization", async () => {
    setup(OK)
    store()
    const promise = restoreSession()
    expect(getState().status).toBe("restoring")
    expect(getState().user).toBeNull()
    await promise
    expect(getState().status).toBe("authenticated")
    expect(getState().user).toEqual(USER)
    expect(getAccessToken()).toBe("AT-NEW")
    expect(localStorage.getItem(STORAGE_KEY)).not.toContain("AT-NEW")
    expect(mock.calls).toHaveLength(1)
    expect(mock.calls[0]?.url).toBe("/api/identity-service/auth/refresh")
    expect(mock.calls[0]?.body).toEqual({ refreshToken: "RT-ABC" })
    expect(mock.calls[0]?.authorization).toBeNull()
    // bản ghi giữ nguyên (refresh token không đổi)
    expect(readStoredRecord()).toEqual(RECORD)
  })

  it("gọi hai lần liên tiếp (StrictMode) chỉ sinh một lệnh /auth/refresh", async () => {
    setup(() => ({ status: 200, data: { accessToken: "AT-NEW" } }))
    store()
    await Promise.all([restoreSession(), restoreSession()])
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    expect(getState().status).toBe("authenticated")
  })
})

describe("restoreSession: không có bản ghi hoặc bản ghi hỏng", () => {
  it("không có bản ghi → anonymous ngay, không gọi máy chủ", async () => {
    setup({ status: 500 })
    const promise = restoreSession()
    expect(getState().status).toBe("anonymous")
    await promise
    expect(mock.calls).toHaveLength(0)
  })

  const BAD: Array<[string, unknown]> = [
    ["JSON hỏng", "{không phải json"],
    ["thiếu refreshToken", { v: 1, user: USER }],
    ["thiếu user", { v: 1, refreshToken: "x" }],
    ["thiếu trường của user", { v: 1, refreshToken: "x", user: { id: 1, email: "a@b.vn" } }],
    ["phiên bản lạ (v = 2)", { ...RECORD, v: 2 }],
    ["refreshToken sai kiểu", { ...RECORD, refreshToken: 123 }],
  ]
  for (const [name, record] of BAD) {
    it(`${name}: bản ghi bị xóa, anonymous, không ném lỗi, không gọi máy chủ`, async () => {
      setup({ status: 500 })
      store(record)
      await expect(restoreSession()).resolves.toBeUndefined()
      expect(getState().status).toBe("anonymous")
      expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
      expect(mock.calls).toHaveLength(0)
    })
  }
})

describe("restoreSession: máy chủ khẳng định phiên không dùng được", () => {
  it("401 INVALID_REFRESH_TOKEN → xóa phiên, anonymous, thông báo hết hạn", async () => {
    setup({ status: 401, data: { code: "INVALID_REFRESH_TOKEN" } })
    store()
    await restoreSession()
    expect(getState().status).toBe("anonymous")
    expect(getState().user).toBeNull()
    expect(getAccessToken()).toBeNull()
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
    expect(getState().notice).toEqual({ kind: "info", text: EXPIRED })
  })

  it("403 ACCOUNT_LOCKED → xóa phiên, thông báo tài khoản bị khóa", async () => {
    setup({ status: 403, data: { code: "ACCOUNT_LOCKED" } })
    store()
    await restoreSession()
    expect(getState().status).toBe("anonymous")
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
    expect(getState().notice).toEqual({ kind: "error", text: LOCKED })
  })

  it("400 VALIDATION_ERROR → xóa phiên", async () => {
    setup({ status: 400, data: { code: "VALIDATION_ERROR", errors: [{ field: "refreshToken", message: "x" }] } })
    store()
    await restoreSession()
    expect(getState().status).toBe("anonymous")
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
  })
})

describe("restoreSession: lỗi tạm thời giữ bản ghi", () => {
  const TRANSIENT: Array<[string, Reply]> = [
    ["mất mạng", { networkError: true }],
    ["quá hạn (timeout)", { timeout: true }],
    ["429", { status: 429, data: { code: "TOO_MANY_REQUESTS" } }],
    ["503", { status: 503, data: { code: "SERVICE_UNAVAILABLE" } }],
    ["500", { status: 500 }],
  ]
  for (const [name, reply] of TRANSIENT) {
    it(`${name} → restore-failed, bản ghi được GIỮ, không có thông báo`, async () => {
      setup(reply)
      store()
      await restoreSession()
      expect(getState().status).toBe("restore-failed")
      expect(localStorage.getItem(STORAGE_KEY)).not.toBeNull()
      expect(readStoredRecord()).toEqual(RECORD)
      expect(getState().notice).toBeNull()
      expect(getAccessToken()).toBeNull()
    })
  }

  it("retryRestore từ restore-failed → restoring rồi authenticated khi máy chủ trả lại", async () => {
    setup((_request, nth) => (nth === 1 ? { networkError: true } : { status: 200, data: { accessToken: "AT-2" } }))
    store()
    await restoreSession()
    expect(getState().status).toBe("restore-failed")
    const promise = retryRestore()
    expect(getState().status).toBe("restoring")
    await promise
    expect(getState().status).toBe("authenticated")
    expect(getState().user).toEqual(USER)
    expect(getAccessToken()).toBe("AT-2")
    expect(mock.count("POST", "/auth/refresh")).toBe(2)
  })

  it("retryRestore khi máy chủ vẫn lỗi → lại restore-failed", async () => {
    setup({ status: 503, data: { code: "SERVICE_UNAVAILABLE" } })
    store()
    await restoreSession()
    await retryRestore()
    expect(getState().status).toBe("restore-failed")
    expect(readStoredRecord()).toEqual(RECORD)
  })
})

describe("restoreSession: không dùng đồng hồ máy khách", () => {
  it("không đọc expiresIn: phản hồi thiếu expiresIn vẫn khôi phục được", async () => {
    setup({ status: 200, data: { accessToken: "AT-X" } })
    store()
    await restoreSession()
    expect(getState().status).toBe("authenticated")
  })
})
