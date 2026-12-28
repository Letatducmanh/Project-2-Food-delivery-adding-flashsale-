import { describe, expect, it } from "vitest"
import { isSafeInternalPath, loginRedirectState, postLogoutDestination, resolveAfterLogin } from "@/features/auth/redirect"

describe("isSafeInternalPath: chỉ nhận đường dẫn nội bộ", () => {
  it.each(["/", "/nha-hang/ho-so", "/quan-tri/tong-quan?tab=1#a", "/gio-hang"])("nhận %s", (path) => {
    expect(isSafeInternalPath(path)).toBe(true)
  })

  it.each([
    ["đường ngoài tên miền khác", "https://evil.com/x"],
    ["cùng lược đồ http", "http://localhost:5173/"],
    ["hai dấu gạch chéo (protocol-relative)", "//evil.com"],
    ["gạch chéo rồi gạch ngược", "/\\evil.com"],
    ["javascript:", "javascript:alert(1)"],
    ["data:", "data:text/html,x"],
    ["không bắt đầu bằng /", "nha-hang/ho-so"],
    ["rỗng", ""],
    ["ký tự điều khiển (xuống dòng)", "/ok\n//evil.com"],
    ["ký tự điều khiển (tab)", "/\t/evil.com"],
    ["ký tự NUL", "/a\u0000b"],
    ["DEL", "/a\u007fb"],
  ])("từ chối %s", (_name, path) => {
    expect(isSafeInternalPath(path)).toBe(false)
  })

  it("không bao giờ quay lại ba trang xác thực (kể cả có query, hash, chữ hoa, dấu / cuối)", () => {
    for (const path of ["/dang-nhap", "/dang-ky", "/dang-ky-doi-tac", "/dang-nhap?x=1", "/Dang-Nhap", "/dang-ky/", "/dang-ky-doi-tac#a"]) {
      expect(isSafeInternalPath(path)).toBe(false)
    }
  })

  it("giá trị không phải chuỗi bị từ chối", () => {
    expect(isSafeInternalPath(undefined)).toBe(false)
    expect(isSafeInternalPath(null)).toBe(false)
    expect(isSafeInternalPath(42)).toBe(false)
  })
})

describe("resolveAfterLogin", () => {
  it("quay lại trang đang dở khi an toàn và đủ vai trò", () => {
    expect(resolveAfterLogin({ pathname: "/nha-hang/ho-so", search: "?a=1", hash: "#x" }, ["MERCHANT"])).toBe(
      "/nha-hang/ho-so?a=1#x"
    )
    expect(resolveAfterLogin("/", ["CUSTOMER"])).toBe("/")
  })

  it("không có from → khu mặc định", () => {
    expect(resolveAfterLogin(undefined, ["ADMIN"])).toBe("/quan-tri/tong-quan")
    expect(resolveAfterLogin(null, ["MERCHANT"])).toBe("/nha-hang/don-hang")
    expect(resolveAfterLogin(undefined, ["CUSTOMER"])).toBe("/")
  })

  it("from ngoài tên miền hoặc độc hại → khu mặc định", () => {
    expect(resolveAfterLogin("//evil.com", ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin("https://evil.com", ["MERCHANT"])).toBe("/nha-hang/don-hang")
    expect(resolveAfterLogin("/\\evil", ["ADMIN"])).toBe("/quan-tri/tong-quan")
    expect(resolveAfterLogin("javascript:alert(1)", ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin({ pathname: "//evil.com", search: "", hash: "" }, ["CUSTOMER"])).toBe("/")
  })

  it("from là trang cần vai trò mà người dùng không có → khu mặc định", () => {
    expect(resolveAfterLogin({ pathname: "/quan-tri/tong-quan", search: "", hash: "" }, ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin("/quan-tri/tong-quan", ["MERCHANT"])).toBe("/nha-hang/don-hang")
    expect(resolveAfterLogin("/nha-hang/ho-so", ["ADMIN"])).toBe("/quan-tri/tong-quan")
  })

  it("không quay lại trang xác thực", () => {
    expect(resolveAfterLogin("/dang-nhap", ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin({ pathname: "/dang-ky", search: "", hash: "" }, ["MERCHANT"])).toBe("/nha-hang/don-hang")
  })

  it("người dùng không có vai trò nào biết: homeFor([]) = /", () => {
    expect(resolveAfterLogin(undefined, [])).toBe("/")
    expect(resolveAfterLogin("/nha-hang/ho-so", [])).toBe("/")
    // 009: /gio-hang cần CUSTOMER nên người không vai trò về khu mặc định.
    expect(resolveAfterLogin("/gio-hang", [])).toBe("/")
  })

  it("from có hình dạng lạ không gây lỗi", () => {
    expect(resolveAfterLogin({ pathname: 5 }, ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin({}, ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin(123, ["CUSTOMER"])).toBe("/")
  })
})

describe("loginRedirectState (009, nút Thêm khi chưa đăng nhập)", () => {
  it("trả { from: { pathname, search, hash } } của vị trí hiện tại", () => {
    expect(loginRedirectState({ pathname: "/quan/5", search: "?x", hash: "#y" })).toEqual({
      from: { pathname: "/quan/5", search: "?x", hash: "#y" },
    })
  })

  it("from dựng được qua isSafeInternalPath", () => {
    const { from } = loginRedirectState({ pathname: "/quan/5", search: "?x", hash: "#y" })
    expect(isSafeInternalPath(`${from.pathname}${from.search}${from.hash}`)).toBe(true)
  })

  it("khách hàng đăng nhập xong quay lại đúng trang quán", () => {
    const { from } = loginRedirectState({ pathname: "/quan/5", search: "?x", hash: "#y" })
    expect(resolveAfterLogin(from, ["CUSTOMER"])).toBe("/quan/5?x#y")
  })

  it("chủ quán với from=/gio-hang về khu mặc định của mình", () => {
    const { from } = loginRedirectState({ pathname: "/gio-hang", search: "", hash: "" })
    expect(resolveAfterLogin(from, ["MERCHANT"])).toBe("/nha-hang/don-hang")
  })
})

describe("postLogoutDestination (spec US7 kịch bản 1)", () => {
  it("đang ở trang công khai thì ở lại", () => {
    expect(postLogoutDestination("/")).toBe("/")
  })

  it("đang ở khu cần đăng nhập thì sang /dang-nhap, không kèm from", () => {
    expect(postLogoutDestination("/nha-hang/ho-so")).toBe("/dang-nhap")
    expect(postLogoutDestination("/quan-tri/tong-quan")).toBe("/dang-nhap")
    expect(postLogoutDestination("/nha-hang/khong-co-trang-nay")).toBe("/dang-nhap")
  })

  it("009: đăng xuất ở ba khu khách hàng → /dang-nhap; ở trang quán thì ở lại", () => {
    expect(postLogoutDestination("/gio-hang")).toBe("/dang-nhap")
    expect(postLogoutDestination("/thanh-toan")).toBe("/dang-nhap")
    expect(postLogoutDestination("/don-hang/41")).toBe("/dang-nhap")
    expect(postLogoutDestination("/quan/5")).toBe("/quan/5")
  })
})
