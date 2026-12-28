import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { login, registerCustomer } from "@/features/auth/api/authApi"
import {
  expire,
  getAccessToken,
  getState,
  refreshOnce,
  resetSessionStoreForTests,
  setSession,
  STORAGE_KEY,
} from "@/features/auth/session/sessionStore"
import { ApiError } from "@/lib/errors"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

const USER = { id: 7, email: "khach@example.com", fullName: "Khách Thử", roles: ["CUSTOMER"] }
const EXPIRED = "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"

const UNAUTH: Reply = { status: 401, data: { code: "UNAUTHENTICATED" } }
const REFRESH_OK: Scenario = {
  method: "POST",
  url: "/auth/refresh",
  delayMs: 20,
  respond: { status: 200, data: { accessToken: "NEW", tokenType: "Bearer", expiresIn: 900 } },
}
/** Dữ liệu được bảo vệ: chỉ token "NEW" được chấp nhận. */
const PROTECTED: Scenario = {
  method: "GET",
  url: "/data",
  respond: (request) => (request.authorization === "Bearer NEW" ? { status: 200, data: { ok: true } } : UNAUTH),
}

let mock: MockAdapter
let uninstall: () => void

function setup(scenarios: Scenario[], signedIn = true) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken, refresh: refreshOnce, expire })
  if (signedIn) setSession({ accessToken: "OLD", refreshToken: "RT-1", user: USER })
}

beforeEach(() => resetSessionStoreForTests())
afterEach(() => {
  uninstall?.()
  resetSessionStoreForTests()
})

describe("làm mới token một lần duy nhất", () => {
  it("N=5 yêu cầu đồng thời gặp 401 UNAUTHENTICATED chỉ sinh ĐÚNG MỘT lệnh /auth/refresh; cả năm được gửi lại một lần với token mới và thành công", async () => {
    setup([PROTECTED, REFRESH_OK])
    const results = await Promise.all(Array.from({ length: 5 }, () => http.get("/data")))
    expect(results.map((r) => r.status)).toEqual([200, 200, 200, 200, 200])
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    const data = mock.calls.filter((c) => c.url === "/data")
    expect(data).toHaveLength(10)
    expect(data.filter((c) => !c.retried).every((c) => c.authorization === "Bearer OLD")).toBe(true)
    const retried = data.filter((c) => c.retried)
    expect(retried).toHaveLength(5)
    expect(retried.every((c) => c.authorization === "Bearer NEW")).toBe(true)
    expect(getAccessToken()).toBe("NEW")
    expect(getState().status).toBe("authenticated")
    // refresh token và user không đổi; access token KHÔNG nằm trong localStorage
    expect(localStorage.getItem(STORAGE_KEY)).not.toContain("NEW")
  })

  it("lệnh /auth/refresh dùng refresh token đã lưu và không kèm Authorization", async () => {
    setup([PROTECTED, REFRESH_OK])
    await http.get("/data")
    const refreshCall = mock.calls.find((c) => c.url.endsWith("/auth/refresh"))
    expect(refreshCall?.body).toEqual({ refreshToken: "RT-1" })
    expect(refreshCall?.authorization).toBeNull()
  })

  it("sau khi làm mới, yêu cầu kế tiếp dùng thẳng token mới, không làm mới lại", async () => {
    setup([PROTECTED, REFRESH_OK])
    await http.get("/data")
    await http.get("/data")
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
  })

  it("hai đợt hết hạn nối tiếp: mỗi đợt một lệnh refresh (inflight được xóa khi xong)", async () => {
    let round = 0
    const scenarios: Scenario[] = [
      {
        method: "GET",
        url: "/data",
        respond: (request) => {
          const good = round === 0 ? "Bearer T1" : "Bearer T2"
          return request.authorization === good ? { status: 200, data: {} } : UNAUTH
        },
      },
      {
        method: "POST",
        url: "/auth/refresh",
        delayMs: 10,
        respond: () => ({ status: 200, data: { accessToken: round === 0 ? "T1" : "T2" } }),
      },
    ]
    setup(scenarios)
    await Promise.all([http.get("/data"), http.get("/data")])
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    round = 1
    await Promise.all([http.get("/data"), http.get("/data")])
    expect(mock.count("POST", "/auth/refresh")).toBe(2)
  })
})

describe("hết phiên", () => {
  it("yêu cầu đã thử lại mà vẫn 401 UNAUTHENTICATED → expire, KHÔNG thử lần hai", async () => {
    setup([{ method: "GET", url: "/data", respond: UNAUTH }, REFRESH_OK])
    const error = await http.get("/data").catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).code).toBe("UNAUTHENTICATED")
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    expect(mock.calls.filter((c) => c.url === "/data")).toHaveLength(2)
    expect(getState().status).toBe("anonymous")
    expect(getAccessToken()).toBeNull()
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
    expect(getState().notice).toEqual({ kind: "info", text: EXPIRED })
  })

  it("/auth/refresh bị từ chối (401 INVALID_REFRESH_TOKEN) → không lặp vô hạn: đúng một lệnh refresh, phiên bị xóa, cả năm yêu cầu thất bại", async () => {
    setup([
      PROTECTED,
      { method: "POST", url: "/auth/refresh", delayMs: 10, respond: { status: 401, data: { code: "INVALID_REFRESH_TOKEN" } } },
    ])
    const results = await Promise.allSettled(Array.from({ length: 5 }, () => http.get("/data")))
    expect(results.every((r) => r.status === "rejected")).toBe(true)
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
    expect(mock.calls.filter((c) => c.url === "/data")).toHaveLength(5)
    expect(getState().status).toBe("anonymous")
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull()
    expect(getState().notice?.text).toBe(EXPIRED)
  })

  it("/auth/refresh trả 403 ACCOUNT_LOCKED → phiên bị xóa, thông báo tài khoản bị khóa", async () => {
    setup([PROTECTED, { method: "POST", url: "/auth/refresh", respond: { status: 403, data: { code: "ACCOUNT_LOCKED" } } }])
    await http.get("/data").catch(() => undefined)
    expect(getState().status).toBe("anonymous")
    expect(getState().notice?.text).toBe("Tài khoản đã bị khóa")
  })

  it("không có refresh token (bản ghi mất) → expire, không gọi /auth/refresh", async () => {
    setup([PROTECTED, REFRESH_OK])
    localStorage.removeItem(STORAGE_KEY)
    await http.get("/data").catch(() => undefined)
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
    expect(getState().status).toBe("anonymous")
    expect(getState().notice?.text).toBe(EXPIRED)
  })

  it("đang ở anonymous (đã đăng xuất): 401 muộn không dựng lại thông báo hết hạn", async () => {
    setup([PROTECTED, REFRESH_OK], false)
    await http.get("/data").catch(() => undefined)
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
    expect(getState().notice).toBeNull()
  })

  it("đăng xuất (xóa phiên) trong lúc đang làm mới: kết quả muộn bị bỏ, không có token bộ nhớ", async () => {
    setup([PROTECTED, REFRESH_OK])
    const pending = http.get("/data").catch((e: unknown) => e)
    await new Promise((resolve) => setTimeout(resolve, 5))
    expire("expired")
    const error = await pending
    expect(error).toBeInstanceOf(ApiError)
    expect(getAccessToken()).toBeNull()
    expect(getState().status).toBe("anonymous")
  })
})

describe("điều kiện KHÔNG làm mới", () => {
  it("401 INVALID_CREDENTIALS của /auth/login không bao giờ kích hoạt /auth/refresh", async () => {
    setup([{ method: "POST", url: "/auth/login", respond: { status: 401, data: { code: "INVALID_CREDENTIALS" } } }, REFRESH_OK])
    const error = await login({ email: "a@b.vn", password: "x" }).catch((e: unknown) => e)
    expect((error as ApiError).code).toBe("INVALID_CREDENTIALS")
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
    expect(getState().status).toBe("authenticated") // phiên cũ không bị đụng
  })

  it("ngay cả 401 UNAUTHENTICATED ở đăng nhập, đăng ký cũng không làm mới (cờ skipAuthRefresh)", async () => {
    setup([
      { method: "POST", url: "/auth/login", respond: UNAUTH },
      { method: "POST", url: "/auth/register/customer", respond: UNAUTH },
      REFRESH_OK,
    ])
    await login({ email: "a@b.vn", password: "x" }).catch(() => undefined)
    await registerCustomer({ fullName: "A", email: "a@b.vn", phone: "0900000000", password: "abc12345" }).catch(() => undefined)
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
  })

  it("đăng ký, đăng nhập, làm mới không gắn Authorization dù đang có access token", async () => {
    setup([
      { method: "POST", url: "/auth/login", respond: { status: 200, data: { accessToken: "A", refreshToken: "R", user: USER } } },
      { method: "POST", url: "/auth/register/customer", respond: { status: 201, data: USER } },
      PROTECTED,
      REFRESH_OK,
    ])
    await login({ email: "a@b.vn", password: "x" })
    await registerCustomer({ fullName: "A", email: "a@b.vn", phone: "0900000000", password: "abc12345" })
    await refreshOnce()
    const auth = mock.calls.filter((c) => /\/auth\//.test(c.url)).map((c) => c.authorization)
    expect(auth).toEqual([null, null, null])
  })

  it("401 có code KHÁC UNAUTHENTICATED (hoặc không có code) không kích hoạt làm mới", async () => {
    setup([
      { method: "GET", url: "/a", respond: { status: 401, data: { code: "SOMETHING_ELSE" } } },
      { method: "GET", url: "/b", respond: { status: 401 } },
      REFRESH_OK,
    ])
    await http.get("/a").catch(() => undefined)
    await http.get("/b").catch(() => undefined)
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
    expect(getState().status).toBe("authenticated")
  })

  it("403 và 5xx của yêu cầu thường không kích hoạt làm mới", async () => {
    setup([
      { method: "GET", url: "/a", respond: { status: 403, data: { code: "FORBIDDEN" } } },
      { method: "GET", url: "/b", respond: { status: 503, data: { code: "SERVICE_UNAVAILABLE" } } },
      REFRESH_OK,
    ])
    await http.get("/a").catch(() => undefined)
    await http.get("/b").catch(() => undefined)
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
  })
})

describe("lỗi tạm thời khi làm mới KHÔNG xóa phiên", () => {
  const CASES: Array<[string, Reply]> = [
    ["mất mạng", { networkError: true }],
    ["timeout", { timeout: true }],
    ["429", { status: 429, data: { code: "TOO_MANY_REQUESTS" } }],
    ["503", { status: 503, data: { code: "SERVICE_UNAVAILABLE" } }],
  ]
  for (const [name, reply] of CASES) {
    it(`${name}: yêu cầu thất bại nhưng phiên và bản ghi được giữ`, async () => {
      setup([PROTECTED, { method: "POST", url: "/auth/refresh", respond: reply }])
      const error = await http.get("/data").catch((e: unknown) => e)
      expect(error).toBeInstanceOf(ApiError)
      expect(getState().status).toBe("authenticated")
      expect(getState().notice).toBeNull()
      expect(localStorage.getItem(STORAGE_KEY)).not.toBeNull()
      expect(getAccessToken()).toBe("OLD")
      expect(mock.count("POST", "/auth/refresh")).toBe(1)
    })
  }

  it("sau lỗi tạm thời, lần sau thử làm mới lại được (inflight đã được xóa)", async () => {
    setup([
      PROTECTED,
      {
        method: "POST",
        url: "/auth/refresh",
        respond: (_request, nth) => (nth === 1 ? { networkError: true } : { status: 200, data: { accessToken: "NEW" } }),
      },
    ])
    await http.get("/data").catch(() => undefined)
    const ok = await http.get("/data")
    expect(ok.status).toBe(200)
    expect(mock.count("POST", "/auth/refresh")).toBe(2)
  })
})

// 017: ảnh món có đăng nhập tải bằng `responseType: "blob"` nên thân lỗi cũng là Blob.
describe("thân lỗi là Blob", () => {
  const blob = (text: string) => new Blob([text], { type: "application/json" })
  const IMAGE = "/dishes/31/image"

  it("401 UNAUTHENTICATED: làm mới token rồi tải lại được ảnh", async () => {
    const image = new Blob(["anh"], { type: "image/png" })
    setup([
      {
        method: "GET",
        url: IMAGE,
        respond: ({ authorization }) =>
          authorization === "Bearer NEW" ? { status: 200, data: image } : { status: 401, data: blob('{"code":"UNAUTHENTICATED"}') },
      },
      REFRESH_OK,
    ])
    const { data } = await http.get<Blob>(IMAGE, { responseType: "blob" })
    expect(data).toBe(image)
    expect(mock.count("POST", "/auth/refresh")).toBe(1)
  })

  it("lỗi khác: đọc được mã lỗi của máy chủ", async () => {
    setup([{ method: "GET", url: IMAGE, respond: { status: 404, data: blob('{"code":"DISH_NOT_FOUND"}') } }])
    const error = await http.get(IMAGE, { responseType: "blob" }).catch((e: unknown) => e)
    expect(error).toMatchObject({ status: 404, code: "DISH_NOT_FOUND" })
  })

  it("không phải JSON: vẫn là lỗi của máy chủ, không làm mới", async () => {
    setup([{ method: "GET", url: IMAGE, respond: { status: 401, data: blob("<html>") } }, REFRESH_OK])
    const error = await http.get(IMAGE, { responseType: "blob" }).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ kind: "http", status: 401, code: undefined })
    expect(mock.count("POST", "/auth/refresh")).toBe(0)
  })
})
