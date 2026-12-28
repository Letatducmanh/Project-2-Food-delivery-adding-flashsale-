import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import {
  DOCUMENTS,
  documentUrl,
  DOCUMENTS_URL,
  headerCount,
  license,
  LIST,
  newProfile,
  openRestaurant,
  PROFILES_URL,
  renderAdmin,
  restaurantUrl,
  safety,
  startAdminSession,
  stopAdminSession,
  tabCount,
} from "@/test/adminHarness"
import { OTHER_ADMIN_ID } from "@/test/adminServer"
import { advance, click, failure, wait } from "@/test/merchantHarness"

beforeEach(() => {
  startAdminSession()
  window.scrollTo = vi.fn()
})
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const dialog = () => screen.queryByRole("alertdialog")
const inDialog = () => within(screen.getByRole("alertdialog"))
const cards = () => screen.queryAllByRole("heading", { level: 2, hidden: true }).filter((heading) => !heading.closest("[role=alertdialog]")).map((heading) => heading.textContent)
const rows = () => screen.queryAllByRole("row").slice(1)
const notice = () => within(screen.getByRole("main", { hidden: true })).queryByText(/^Đã (duyệt|từ chối) giấy|vừa được xử lý/)?.closest<HTMLElement>("[data-slot=alert]")
const place = (router: { state: { location: { pathname: string; search: string } } }) => router.state.location.pathname + router.state.location.search
const reasonBox = () => inDialog().getByRole<HTMLTextAreaElement>("textbox", { name: "Lý do từ chối" })

/** Ba quán đã duyệt: quán 1 một giấy mới, quán 2 hai giấy mới. Kèm một hồ sơ mới. */
const seed = () => [
  openRestaurant(1, safety(19, { uploadedAt: "2026-12-27T09:20:00Z", fileSizeBytes: 1_258_291 })),
  openRestaurant(2, license(28, { uploadedAt: "2026-12-28T01:35:00Z" }), safety(29, { uploadedAt: "2026-12-28T01:37:00Z" })),
  newProfile(5),
]

describe("thẻ 'Hồ sơ mới'", () => {
  it("bảng theo thứ tự khai, đủ cột, huy hiệu bỏ số 0, 'Xét duyệt' tới trang chi tiết", async () => {
    await renderAdmin(LIST, [
      newProfile(2, { submittedAt: "2026-12-28T01:02:00Z", province: "Nghệ An" }),
      newProfile(1, {
        submittedAt: "2026-12-27T02:15:00Z",
        documents: [license(11, { status: "APPROVED" }), safety(12)],
      }),
      newProfile(3, { submittedAt: "2026-12-28T03:40:00Z", documents: [license(31, { status: "REJECTED" }), safety(32)] }),
    ])
    expect(screen.getByText("Hồ sơ khai trước nằm trên cùng.")).toBeTruthy()
    expect(screen.getAllByRole("columnheader").map((cell) => cell.textContent)).toEqual(["Quán", "Tỉnh / Thành phố", "Khai hồ sơ lúc", "Giấy tờ", "Thao tác"])
    expect(rows().map((row) => within(row).getAllByRole("cell").map((cell) => cell.textContent))).toEqual([
      ["Quán 1", "TP. Hồ Chí Minh", "27/12/2026 09:15", "1 đã duyệt1 chờ duyệt", "Xét duyệt Quán 1"],
      ["Quán 2", "Nghệ An", "28/12/2026 08:02", "2 chờ duyệt", "Xét duyệt Quán 2"],
      ["Quán 3", "TP. Hồ Chí Minh", "28/12/2026 10:40", "1 chờ duyệt1 bị từ chối", "Xét duyệt Quán 3"],
    ])
    expect(screen.getByRole("link", { name: "Xét duyệt Quán 1" }).getAttribute("href")).toBe(`${LIST}/1`)
  })

  it("trống", async () => {
    await renderAdmin(LIST, [])
    expect(screen.getByText("Không có hồ sơ nào chờ duyệt")).toBeTruthy()
    expect([tabCount("Hồ sơ mới"), tabCount("Giấy mới")]).toEqual([0, 0])
  })
})

describe("thẻ 'Giấy mới'", () => {
  it("mỗi quán một thẻ, chỉ giấy đang chờ, đủ thông tin và ba nút", async () => {
    await renderAdmin(DOCUMENTS, seed())
    expect(screen.getByText("Các quán này vẫn đang bán. Duyệt thì giấy mới thay giấy cũ.")).toBeTruthy()
    expect(cards()).toEqual(["Quán 1", "Quán 2"])
    expect(screen.getAllByRole("heading", { level: 3 })).toHaveLength(3)
    expect(screen.getByText("an-toan-19.pdf")).toBeTruthy()
    expect(screen.getByText("· 1,2 MB · Nộp 27/12/2026 16:20")).toBeTruthy()
    for (const verb of ["Xem tệp", "Từ chối", "Duyệt"]) {
      expect(button(`${verb} Giấy chứng nhận an toàn thực phẩm, Quán 1`)).toBeTruthy()
    }
    expect(screen.getByRole("link", { name: "Xem hồ sơ Quán 1" }).getAttribute("href")).toBe(`${LIST}/1?the=giay-moi`)
  })

  it("trống", async () => {
    await renderAdmin(DOCUMENTS, [newProfile(5)])
    expect(screen.getByText("Không có giấy nào chờ xem")).toBeTruthy()
  })
})

describe("tải, lỗi, phân trang", () => {
  const many = (count: number) => Array.from({ length: count }, (_, index) => newProfile(index + 1))

  it("đang tải có khung xương; lỗi có thẻ lỗi, 'Thử lại' thì hiện danh sách", async () => {
    await renderAdmin(LIST, [newProfile(1)], (serve) => [
      {
        method: "GET",
        url: PROFILES_URL,
        respond: async (request, nth) => {
          await wait(500)
          return nth === 1 ? failure(503, "DOWN", { traceId: "abc" }) : serve(request)
        },
      },
    ])
    expect(screen.getByRole("status", { name: "Đang tải danh sách" })).toBeTruthy()
    await advance(600)
    const error = within(screen.getByRole("alert"))
    expect(error.getByText("Không tải được danh sách")).toBeTruthy()
    expect(error.getByText("Mã tham chiếu: abc")).toBeTruthy()
    // Trong lúc tự hỏi lại thì giữ khối lỗi.
    await click(error.getByRole("button", { name: "Thử lại" }))
    expect(screen.queryByRole("status", { name: "Đang tải danh sách" })).toBeNull()
    await advance(600)
    expect(rows()).toHaveLength(1)
  })

  it("hỏi lại bị lỗi mà còn dữ liệu cũ: giữ danh sách, nói sẽ tự thử lại, rồi hết", async () => {
    await renderAdmin(LIST, [newProfile(1)], (serve) => [
      { method: "GET", url: PROFILES_URL, respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    const text = "Chưa cập nhật được danh sách, sẽ tự thử lại."
    await advance(15_100)
    expect(screen.getByText(text)).toBeTruthy()
    expect(rows()).toHaveLength(1)
    await advance(15_100)
    expect(screen.queryByText(text)).toBeNull()
  })

  it("trang trên địa chỉ gửi đúng cho API; đổi trang, đổi thẻ đổi địa chỉ; chi tiết mang theo chỗ đang đứng", async () => {
    const { router, requests } = await renderAdmin(`${LIST}?trang=2`, [...many(25), ...seed().slice(0, 2)])
    expect(requests.find(({ url }) => url === PROFILES_URL)?.params).toEqual({ page: 1, size: 20 })
    expect(rows()).toHaveLength(5)
    expect(within(rows()[0]).getByRole("link").getAttribute("href")).toMatch(/\?trang=2$/)
    await click(button("Trang 1"))
    expect(place(router)).toBe(LIST)
    expect(rows()).toHaveLength(20)
    await click(button(/^Giấy mới/))
    expect(place(router)).toBe(DOCUMENTS)
    expect(cards()).toEqual(["Quán 1", "Quán 2"])
    await click(button(/^Hồ sơ mới/))
    expect(place(router)).toBe(LIST)
  })

  it.each([
    [`${LIST}?trang=9`, `${LIST}?trang=2`],
    [`${LIST}?the=la&trang=0`, `${LIST}?the=la&trang=0`],
  ])("địa chỉ %s → %s", async (entry, expected) => {
    const { router } = await renderAdmin(entry, many(25))
    await advance(50)
    expect(place(router)).toBe(expected)
    expect(rows().length).toBeGreaterThan(0)
  })

  it("cả hai danh sách hỏi lại mỗi 15 giây, tab ẩn thì ngừng", async () => {
    const { mock, server } = await renderAdmin(LIST, [newProfile(1)])
    server.restaurants.push(newProfile(2))
    await advance(15_100)
    expect(rows()).toHaveLength(2)
    expect(mock.count("GET", DOCUMENTS_URL)).toBe(2)
    act(() => focusManager.setFocused(false))
    await advance(60_000)
    expect(mock.count("GET", PROFILES_URL)).toBe(2)
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(mock.count("GET", PROFILES_URL)).toBe(3)
  })
})

describe("duyệt giấy mới", () => {
  const approve = "Duyệt Giấy chứng nhận an toàn thực phẩm, Quán 1"

  it("luôn hỏi lại; 'Quay lại' không gửi gì, con trỏ về nút vừa bấm", async () => {
    const { writes } = await renderAdmin(DOCUMENTS, seed())
    await click(button(approve))
    expect(inDialog().getByRole("heading").textContent).toBe("Duyệt giấy mới?")
    expect(inDialog().getByText("Giấy chứng nhận an toàn thực phẩm: an-toan-19.pdf. Giấy cũ cùng loại hết hiệu lực ngay. Không thể hoàn tác.")).toBeTruthy()
    await click(inDialog().getByRole("button", { name: "Quay lại" }))
    expect(dialog()).toBeNull()
    expect(writes()).toEqual([])
    expect(document.activeElement).toBe(button(approve))
  })

  it("giấy cuối của quán: gửi đúng giấy, thẻ quán mất, số ở thanh trên, nút thẻ và danh sách cùng giảm trong một lần vẽ", async () => {
    const { writes, server } = await renderAdmin(DOCUMENTS, seed(), (serve) => [
      // Lượt tải lại sau khi duyệt về chậm: số không được chờ nó.
      {
        method: "GET",
        url: DOCUMENTS_URL,
        respond: async (request, nth) => {
          if (nth > 1) await wait(3_000)
          return serve(request)
        },
      },
    ])
    const seen: string[] = []
    const look = () => `${headerCount()} | ${tabCount("Hồ sơ mới")} + ${tabCount("Giấy mới")} | ${cards().length}`
    expect(look()).toBe("3 | 1 + 2 | 2")
    const observer = new MutationObserver(() => void seen.push(look()))
    observer.observe(document.body, { subtree: true, childList: true, characterData: true })
    await click(button(approve))
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    expect(look()).toBe("2 | 1 + 1 | 1")
    await advance(4_000)
    observer.disconnect()
    expect(look()).toBe("2 | 1 + 1 | 1")
    expect([...new Set(seen)]).toEqual(["3 | 1 + 2 | 2", "2 | 1 + 1 | 1"])
    expect(writes()).toEqual([[documentUrl(1, 19, "approve"), undefined]])
    expect(server.restaurants[0].documents.map((row) => row.status)).toEqual(["APPROVED", "SUPERSEDED", "APPROVED"])
  })

  it("xong thì báo kèm tên quán, con trỏ ở câu báo; mở hộp khác thì câu báo mất", async () => {
    await renderAdmin(DOCUMENTS, seed())
    await click(button(approve))
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    expect(notice()?.textContent).toBe("Quán 1: Đã duyệt giấy chứng nhận an toàn thực phẩm.")
    await advance(20)
    expect(document.activeElement).toBe(notice())
    await click(button("Từ chối Giấy phép kinh doanh, Quán 2"))
    expect(notice()).toBeFalsy()
  })

  it("quán còn giấy khác thì thẻ ở lại, số không đổi", async () => {
    await renderAdmin(DOCUMENTS, seed())
    await click(button("Duyệt Giấy phép kinh doanh, Quán 2"))
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    expect(cards()).toEqual(["Quán 1", "Quán 2"])
    expect(screen.queryByRole("button", { name: "Duyệt Giấy phép kinh doanh, Quán 2" })).toBeNull()
    expect(button("Duyệt Giấy chứng nhận an toàn thực phẩm, Quán 2")).toBeTruthy()
    expect(headerCount()).toBe(3)
  })

  it("bấm đúp chỉ gửi một yêu cầu", async () => {
    const { writes } = await renderAdmin(DOCUMENTS, seed())
    await click(button(approve))
    const confirm = inDialog().getByRole("button", { name: "Duyệt giấy" })
    // Trong cùng một lượt, trước khi nút kịp vẽ lại thành khóa.
    act(() => {
      confirm.click()
      confirm.click()
    })
    await advance(50)
    expect(writes()).toHaveLength(1)
  })

  it("việc cuối của trang cuối: về trang trước", async () => {
    const restaurants = Array.from({ length: 21 }, (_, index) =>
      openRestaurant(index + 1, license(9_000 + index, { uploadedAt: `2026-12-01T00:00:${String(index).padStart(2, "0")}Z` }))
    )
    const { router } = await renderAdmin(`${DOCUMENTS}&trang=2`, restaurants)
    expect(cards()).toEqual(["Quán 21"])
    await click(button("Duyệt Giấy phép kinh doanh, Quán 21"))
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    await advance(100)
    expect(place(router)).toBe(DOCUMENTS)
    expect(cards()).toHaveLength(20)
    expect(tabCount("Giấy mới")).toBe(20)
  })
})

describe("từ chối giấy mới", () => {
  const reject = "Từ chối Giấy chứng nhận an toàn thực phẩm, Quán 1"

  it("bắt buộc lý do, tối đa 500 ký tự, gửi lý do đã bỏ khoảng trắng hai đầu", async () => {
    const { writes } = await renderAdmin(DOCUMENTS, seed())
    await click(button(reject))
    expect(inDialog().getByText("Giấy chứng nhận an toàn thực phẩm: an-toan-19.pdf. Chủ quán thấy lý do này.")).toBeTruthy()
    const confirm = inDialog().getByRole<HTMLButtonElement>("button", { name: "Từ chối giấy" })
    expect(confirm.disabled).toBe(true)
    fireEvent.change(reasonBox(), { target: { value: "   " } })
    expect(confirm.disabled).toBe(true)
    fireEvent.change(reasonBox(), { target: { value: "a".repeat(501) } })
    expect(inDialog().getByText("501/500")).toBeTruthy()
    expect(confirm.disabled).toBe(true)
    fireEvent.change(reasonBox(), { target: { value: "  Ảnh mờ  " } })
    await click(confirm)
    expect(writes()).toEqual([[documentUrl(1, 19, "reject"), { reason: "Ảnh mờ" }]])
    expect(notice()?.textContent).toBe("Quán 1: Đã từ chối giấy chứng nhận an toàn thực phẩm.")
    expect(cards()).toEqual(["Quán 2"])
    expect(headerCount()).toBe(2)
  })
})

describe("người khác cùng xử lý", () => {
  const approve = "Duyệt Giấy chứng nhận an toàn thực phẩm, Quán 1"
  const moved = "Quán 1: Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."

  it("409 ALREADY_PROCESSED: đóng hộp, tải lại, báo ở đầu trang", async () => {
    const { server, writes } = await renderAdmin(DOCUMENTS, seed())
    await click(button(approve))
    Object.assign(server.restaurants[0].documents[2], { status: "REJECTED", reviewedBy: OTHER_ADMIN_ID })
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    expect(writes()).toHaveLength(1)
    expect(dialog()).toBeNull()
    expect(notice()?.textContent).toBe(moved)
    await advance(20)
    expect(document.activeElement).toBe(notice())
    expect(cards()).toEqual(["Quán 2"])
    expect(headerCount()).toBe(2)
  })

  it("giấy đổi trạng thái lúc hộp đang mở: tự đóng và báo, danh sách và số giảm ngay, không gửi gì", async () => {
    const { server, writes } = await renderAdmin(DOCUMENTS, seed())
    await advance(5_000)
    await click(button(approve))
    // Hàng chờ vừa hỏi xong ở giây 15; hồ sơ được hỏi ở giây 20.
    await advance(10_500)
    server.handle("POST", documentUrl(1, 19, "approve"), {}, undefined, OTHER_ADMIN_ID)
    await advance(5_000)
    expect(dialog()).toBeNull()
    expect(notice()?.textContent).toBe(moved)
    expect(cards()).toEqual(["Quán 2"])
    expect(writes()).toEqual([])
  })

  it("chủ quán thay giấy giữa hai lần mở hộp: lần sau hỏi về giấy mới, không so với hồ sơ cũ", async () => {
    const { server } = await renderAdmin(DOCUMENTS, seed())
    await click(button(approve))
    await click(inDialog().getByRole("button", { name: "Quay lại" }))
    server.restaurants[0].documents[2].status = "SUPERSEDED"
    server.restaurants[0].documents.push(safety(20, { uploadedAt: "2026-12-27T10:00:00Z" }))
    await advance(15_100)
    await click(button(approve))
    await advance(100)
    expect(inDialog().getByText(/an-toan-20\.pdf/)).toBeTruthy()
  })

  it("giấy sang trang khác vì hàng chờ ngắn lại thì hộp vẫn mở", async () => {
    const restaurants = Array.from({ length: 21 }, (_, index) =>
      openRestaurant(index + 1, license(9_000 + index, { uploadedAt: `2026-12-01T00:00:${String(index).padStart(2, "0")}Z` }))
    )
    const { server } = await renderAdmin(`${DOCUMENTS}&trang=2`, restaurants)
    await click(button("Duyệt Giấy phép kinh doanh, Quán 21"))
    server.handle("POST", documentUrl(1, 9_000, "approve"), {}, undefined, OTHER_ADMIN_ID)
    await advance(15_100)
    expect(inDialog().getByText(/giay-phep-9020\.pdf/)).toBeTruthy()
  })
})

describe("kết quả không rõ ở danh sách", () => {
  it("máy chủ đã từ chối nhưng mất phản hồi: tải lại rồi đóng hộp, báo đã xong, danh sách và số cùng giảm", async () => {
    const { writes } = await renderAdmin(DOCUMENTS, seed(), (serve) => [
      {
        method: "POST",
        url: /reject$/,
        respond: (request) => {
          serve(request)
          return { networkError: true }
        },
      },
    ])
    await click(button("Từ chối Giấy chứng nhận an toàn thực phẩm, Quán 1"))
    fireEvent.change(reasonBox(), { target: { value: "Ảnh mờ" } })
    await click(inDialog().getByRole("button", { name: "Từ chối giấy" }))
    await advance(100)
    expect(dialog()).toBeNull()
    expect(notice()?.textContent).toBe("Quán 1: Đã từ chối giấy chứng nhận an toàn thực phẩm.")
    expect(cards()).toEqual(["Quán 2"])
    expect(headerCount()).toBe(2)
    expect(writes()).toHaveLength(1)
  })

  it("chỉ theo dõi hồ sơ khi hộp đang mở", async () => {
    const { mock } = await renderAdmin(DOCUMENTS, seed())
    expect(mock.count("GET", restaurantUrl(1))).toBe(0)
    await click(button("Duyệt Giấy chứng nhận an toàn thực phẩm, Quán 1"))
    expect(mock.count("GET", restaurantUrl(1))).toBe(1)
    await click(inDialog().getByRole("button", { name: "Quay lại" }))
    await advance(60_000)
    expect(mock.count("GET", restaurantUrl(1))).toBe(1)
  })
})
