import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import {
  documentUrl,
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
} from "@/test/adminHarness"
import { OTHER_ADMIN_ID, REVIEWED_AT } from "@/test/adminServer"
import { advance, click, failure, wait } from "@/test/merchantHarness"

beforeEach(() => {
  startAdminSession()
  window.scrollTo = vi.fn()
})
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const PAGE = `${LIST}/7`
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const buttons = (name: RegExp) => screen.queryAllByRole<HTMLButtonElement>("button", { name })
const dialog = () => screen.queryByRole("alertdialog")
const inDialog = () => within(screen.getByRole("alertdialog"))
const decision = () => within(screen.getByRole("region", { name: "Quyết định hồ sơ" }))
const alerts = () => [...document.querySelectorAll("main [data-slot=alert]")].map((alert) => alert.textContent)
const reasonBox = () => inDialog().getByRole<HTMLTextAreaElement>("textbox", { name: "Lý do từ chối" })
const profile = (documents: DocumentView[], extra: Partial<RestaurantView> = {}) => newProfile(7, { name: "Bún Bò Cô Ba", documents, ...extra })
const ready = () => profile([license(71, { status: "APPROVED" }), safety(72, { status: "APPROVED" })])
const MOVED = "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."
const NETWORK = "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."

async function openReject(name: string | RegExp, reason: string) {
  await click(button(name))
  fireEvent.change(reasonBox(), { target: { value: reason } })
}

describe("nội dung", () => {
  it("đầu trang, thông tin quán, loại chính trước, mô tả là chữ thuần giữ xuống dòng", async () => {
    await renderAdmin(PAGE, [
      profile([license(71), safety(72)], {
        submittedAt: "2026-12-27T02:15:00Z",
        description: "Nấu từ 5 giờ sáng.\n<b>Bún tươi</b>",
        cuisines: [
          { id: 1, name: "Cơm", slug: "com", icon: "", position: 2 },
          { id: 2, name: "Bún, phở, miến", slug: "bun", icon: "", position: 1 },
        ],
      }),
    ])
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Bún Bò Cô Ba")
    expect(screen.getByText("Khai hồ sơ lúc 27/12/2026 09:15")).toBeTruthy()
    const info = within(screen.getByRole("region", { name: "Thông tin quán" }))
    expect(info.getAllByRole("definition").map((cell) => cell.textContent)).toEqual([
      "0900000000",
      "12 Nguyễn Trãi, Phường Bến Thành, TP. Hồ Chí Minh",
      "15.000₫",
      "Bún, phở, miến, Cơm",
      "Nấu từ 5 giờ sáng.\n<b>Bún tươi</b>",
    ])
    expect(info.getByText(/Bún tươi/).className).toContain("whitespace-pre-line")
  })

  it("chưa có mô tả", async () => {
    await renderAdmin(PAGE, [ready()])
    expect(screen.getByText("Chưa có mô tả")).toBeTruthy()
  })

  it("'Quay lại Nhà hàng' về đúng thẻ và trang đã rời", async () => {
    await renderAdmin(`${PAGE}?the=giay-moi&trang=2`, [ready()])
    expect(screen.getByRole("link", { name: "Quay lại Nhà hàng" }).getAttribute("href")).toBe(`${LIST}?the=giay-moi&trang=2`)
  })

  it.each(["abc", "0", "999"])("mã %s: không tìm thấy quán", async (id) => {
    const { mock } = await renderAdmin(`${LIST}/${id}`, [ready()])
    expect(screen.getByText("Không tìm thấy quán này")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Quay lại Nhà hàng" })).toBeTruthy()
    if (id !== "999") expect(mock.calls.filter((call) => call.url === restaurantUrl(Number(id)))).toEqual([])
  })

  it("đang tải, lỗi, 'Thử lại'", async () => {
    await renderAdmin(PAGE, [ready()], (serve) => [
      {
        method: "GET",
        url: restaurantUrl(7),
        respond: async (request, nth) => {
          await wait(300)
          return nth === 1 ? failure(503, "DOWN") : serve(request)
        },
      },
    ])
    expect(screen.getByRole("status", { name: "Đang tải hồ sơ" })).toBeTruthy()
    await advance(300)
    expect(screen.getByText("Không tải được hồ sơ")).toBeTruthy()
    await click(button("Thử lại"))
    await advance(300)
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Bún Bò Cô Ba")
  })
})

describe("giấy tờ", () => {
  it("quán đã duyệt có giấy mới cùng loại: hai dòng, giấy đang hiệu lực trước, chỉ giấy mới có nút quyết định", async () => {
    await renderAdmin(PAGE, [openRestaurant(7, license(79, { uploadedAt: "2026-12-28T01:35:00Z", fileSizeBytes: 860_160 }))])
    const items = within(screen.getByRole("region", { name: "Giấy tờ" })).getAllByRole("listitem")
    expect(items.map((item) => within(item).getAllByRole("button").map((control) => control.textContent))).toEqual([
      ["Xem tệp Giấy phép kinh doanh, giay-phep-71.pdf"],
      [
        "Xem tệp Giấy phép kinh doanh, giay-phep-79.pdf",
        "Từ chối giấy Giấy phép kinh doanh, giay-phep-79.pdf",
        "Duyệt giấy Giấy phép kinh doanh, giay-phep-79.pdf",
      ],
      ["Xem tệp Giấy chứng nhận an toàn thực phẩm, an-toan-72.pdf"],
    ])
    expect(within(items[0]).getByText("Đã duyệt")).toBeTruthy()
    expect(within(items[1]).getByText("Chờ duyệt")).toBeTruthy()
    expect(within(items[1]).getByText("· 840 KB · Nộp 28/12/2026 08:35")).toBeTruthy()
  })

  it("giấy bị từ chối hiện lý do; hồ sơ bị từ chối thì giấy đang chờ không có nút quyết định", async () => {
    await renderAdmin(PAGE, [
      profile([license(71, { status: "REJECTED", reviewNote: "Ảnh mờ" }), safety(72)], { approvalStatus: "REJECTED", reviewedAt: REVIEWED_AT }),
    ])
    expect(screen.getByText("Lý do: Ảnh mờ")).toBeTruthy()
    expect(buttons(/^Xem tệp/)).toHaveLength(2)
    expect(buttons(/^(Duyệt|Từ chối)/)).toEqual([])
  })
})

describe("thẻ quyết định", () => {
  it.each([
    ["đủ hai giấy đã duyệt", ready(), "Hai giấy đã duyệt. Có thể duyệt hồ sơ.", false],
    ["còn giấy chờ", profile([license(71, { status: "APPROVED" }), safety(72)]), "Duyệt đủ hai giấy rồi mới duyệt được hồ sơ.", true],
    [
      "có giấy bị từ chối",
      profile([license(71, { status: "APPROVED" }), safety(72, { status: "REJECTED", reviewNote: "Mờ" })]),
      "Có giấy bị từ chối. Hãy từ chối hồ sơ để chủ quán thay giấy rồi gửi lại.",
      true,
    ],
  ])("PENDING, %s", async (_name, restaurant, text, locked) => {
    await renderAdmin(PAGE, [restaurant])
    expect(decision().getByText(text)).toBeTruthy()
    expect(decision().getByRole<HTMLButtonElement>("button", { name: "Duyệt hồ sơ" }).disabled).toBe(locked)
    expect(decision().getByRole<HTMLButtonElement>("button", { name: "Từ chối hồ sơ" }).disabled).toBe(false)
  })

  it("APPROVED: chỉ có thời điểm", async () => {
    await renderAdmin(PAGE, [{ ...openRestaurant(7), reviewedAt: REVIEWED_AT }])
    expect(decision().getByText("Đã duyệt lúc 28/12/2026 11:05.")).toBeTruthy()
    expect(decision().queryAllByRole("button")).toEqual([])
  })

  it("REJECTED: thời điểm, lý do, việc tiếp theo", async () => {
    await renderAdmin(PAGE, [profile([license(71), safety(72)], { approvalStatus: "REJECTED", reviewedAt: REVIEWED_AT, reviewNote: "Sai địa chỉ" })])
    expect(decision().getByText("Đã từ chối lúc 28/12/2026 11:05.")).toBeTruthy()
    expect(decision().getByText("Lý do: Sai địa chỉ")).toBeTruthy()
    expect(decision().getByText("Chờ chủ quán sửa và gửi lại.")).toBeTruthy()
    expect(decision().queryAllByRole("button")).toEqual([])
  })
})

describe("duyệt giấy của hồ sơ đang chờ", () => {
  const approveLicense = "Duyệt giấy Giấy phép kinh doanh, giay-phep-71.pdf"

  it("không hỏi lại, gửi đúng giấy, tải lại hồ sơ chứ không ghi DocumentView vào bản đệm", async () => {
    const { writes, mock } = await renderAdmin(PAGE, [profile([license(71), safety(72, { status: "APPROVED" })])])
    await click(button(approveLicense))
    expect(dialog()).toBeNull()
    expect(writes()).toEqual([[documentUrl(7, 71, "approve"), undefined]])
    expect(mock.count("GET", restaurantUrl(7))).toBe(2)
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Bún Bò Cô Ba")
    expect(alerts()).toEqual(["Đã duyệt giấy phép kinh doanh."])
    expect(document.activeElement?.textContent).toBe("Đã duyệt giấy phép kinh doanh.")
    expect(decision().getByText("Hai giấy đã duyệt. Có thể duyệt hồ sơ.")).toBeTruthy()
  })

  it("đang gửi: khóa mọi nút quyết định, bấm đúp và bấm giấy khác không gửi thêm", async () => {
    const { writes } = await renderAdmin(PAGE, [profile([license(71), safety(72)])], (serve) => [
      {
        method: "POST",
        url: /approve$/,
        respond: async (request) => {
          await wait(500)
          return serve(request)
        },
      },
    ])
    const first = button(approveLicense)
    const second = button(/^Duyệt giấy Giấy chứng nhận/)
    // Trong cùng một lượt, trước khi các nút kịp vẽ lại thành khóa.
    act(() => {
      first.click()
      first.click()
      second.click()
    })
    await advance(50)
    expect(button("Đang xử lý…")).toBeTruthy()
    expect(buttons(/^(Duyệt|Từ chối)/).every((control) => control.disabled)).toBe(true)
    await advance(600)
    expect(writes()).toHaveLength(1)
    expect(second.disabled).toBe(false)
  })

  it("máy chủ đã nhận mà tải lại lỗi: không cho bấm lại giấy đó", async () => {
    await renderAdmin(PAGE, [profile([license(71), safety(72)])], (serve) => [
      { method: "GET", url: restaurantUrl(7), respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    await click(button(approveLicense))
    expect(alerts()).toEqual(["Đã duyệt giấy phép kinh doanh."])
    expect(screen.queryByRole("button", { name: approveLicense })).toBeNull()
    expect(screen.getByText("Chưa cập nhật được hồ sơ, sẽ tự thử lại.")).toBeTruthy()
  })

  it("mất phản hồi: báo lỗi ở đầu trang, tải lại thấy đã xong thì đổi thành câu xong việc", async () => {
    const { writes } = await renderAdmin(PAGE, [profile([license(71), safety(72)])], (serve) => [
      {
        method: "POST",
        url: /approve$/,
        respond: (request) => {
          serve(request)
          return { timeout: true }
        },
      },
      {
        method: "GET",
        url: restaurantUrl(7),
        respond: async (request, nth) => {
          if (nth > 1) await wait(500)
          return serve(request)
        },
      },
    ])
    await click(button(approveLicense))
    expect(alerts()).toEqual(["Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả."])
    await advance(600)
    expect(alerts()).toEqual(["Đã duyệt giấy phép kinh doanh."])
    expect(writes()).toHaveLength(1)
  })
})

describe("giấy mới của quán đã duyệt", () => {
  it("hỏi lại; xong thì giấy cũ cùng loại biến mất, viên số ở thanh trên giảm", async () => {
    await renderAdmin(PAGE, [openRestaurant(7, license(79)), newProfile(1)])
    expect(headerCount()).toBe(2)
    await click(button(/^Duyệt giấy/))
    expect(inDialog().getByRole("heading").textContent).toBe("Duyệt giấy mới?")
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    expect(screen.queryByText("giay-phep-71.pdf")).toBeNull()
    expect(screen.getByText("giay-phep-79.pdf")).toBeTruthy()
    expect(headerCount()).toBe(1)
  })

  it("chủ quán vừa thay giấy: gửi đúng giấy đang hiện, không tự đổi sang giấy mới hơn", async () => {
    const { server, writes } = await renderAdmin(PAGE, [openRestaurant(7, license(79))])
    await click(button(/^Duyệt giấy/))
    server.restaurants[0].documents[2].status = "SUPERSEDED"
    server.restaurants[0].documents.push(license(80))
    await click(inDialog().getByRole("button", { name: "Duyệt giấy" }))
    expect(writes()).toEqual([[documentUrl(7, 79, "approve"), undefined]])
    expect(alerts()).toEqual([MOVED])
    expect(screen.getByText("giay-phep-80.pdf")).toBeTruthy()
    expect(screen.queryByText("giay-phep-79.pdf")).toBeNull()
  })
})

describe("quyết định hồ sơ", () => {
  it("duyệt: hộp thoại, gửi, trạng thái mới, thẻ quyết định và số việc chờ đổi theo", async () => {
    const { writes } = await renderAdmin(PAGE, [ready()])
    await click(button("Duyệt hồ sơ"))
    expect(inDialog().getByRole("heading").textContent).toBe("Duyệt hồ sơ Bún Bò Cô Ba?")
    expect(inDialog().getByText("Khách sẽ thấy quán này. Quán nhận đơn được sau khi chủ quán bật nhận đơn. Không thể hoàn tác.")).toBeTruthy()
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    expect(writes()).toEqual([[`${restaurantUrl(7)}/approve`, undefined]])
    expect(alerts()).toEqual(["Đã duyệt hồ sơ Bún Bò Cô Ba."])
    expect(document.activeElement?.textContent).toBe("Đã duyệt hồ sơ Bún Bò Cô Ba.")
    expect(decision().getByText("Đã duyệt lúc 28/12/2026 11:05.")).toBeTruthy()
    expect(headerCount()).toBeNull()
  })

  it("từ chối khi có giấy bị từ chối: gửi lý do, hiện lý do", async () => {
    const { writes } = await renderAdmin(PAGE, [profile([license(71, { status: "REJECTED" }), safety(72)])])
    await openReject("Từ chối hồ sơ", " Thay giấy phép ")
    expect(inDialog().getByRole("heading").textContent).toBe("Từ chối hồ sơ Bún Bò Cô Ba?")
    expect(inDialog().getByText("Chủ quán thấy lý do này, sửa hồ sơ rồi gửi duyệt lại.")).toBeTruthy()
    await click(inDialog().getByRole("button", { name: "Từ chối hồ sơ" }))
    expect(writes()).toEqual([[`${restaurantUrl(7)}/reject`, { reason: "Thay giấy phép" }]])
    expect(alerts()).toEqual(["Đã từ chối hồ sơ Bún Bò Cô Ba."])
    expect(decision().getByText("Lý do: Thay giấy phép")).toBeTruthy()
  })

  it("nút từ chối dùng biểu tượng CircleX, không phải thùng rác", async () => {
    await renderAdmin(PAGE, [ready()])
    await click(button("Từ chối hồ sơ"))
    const icon = inDialog().getByRole("button", { name: "Từ chối hồ sơ" }).querySelector("svg")
    expect(icon?.getAttribute("class")).toContain("lucide-circle-x")
  })

  it("máy chủ chê lý do (400): câu của máy chủ trong hộp, giữ lý do", async () => {
    await renderAdmin(PAGE, [ready()], () => [
      { method: "POST", url: /reject$/, respond: failure(400, "VALIDATION_ERROR", { errors: [{ field: "reason", message: "Lý do quá dài" }] }) },
    ])
    await openReject("Từ chối hồ sơ", "Sai địa chỉ")
    await click(inDialog().getByRole("button", { name: "Từ chối hồ sơ" }))
    expect(inDialog().getByRole("alert").textContent).toBe("Lý do quá dài")
    expect(reasonBox().value).toBe("Sai địa chỉ")
  })

  it.each([
    [409, "DOCUMENTS_NOT_APPROVED", "Còn giấy chưa được duyệt nên chưa duyệt được hồ sơ."],
    [409, "RESTAURANT_STATE_INVALID", "Hồ sơ đang bị từ chối. Chờ chủ quán gửi lại rồi mới xử lý giấy được."],
    [404, "DOCUMENT_NOT_FOUND", "Không tìm thấy giấy này."],
  ])("%i %s: đóng hộp, tải lại, báo ở đầu trang", async (status, code, text) => {
    const { mock } = await renderAdmin(PAGE, [ready()], () => [{ method: "POST", url: /approve$/, respond: failure(status, code) }])
    await click(button("Duyệt hồ sơ"))
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([text])
    expect(mock.count("GET", restaurantUrl(7))).toBe(2)
  })

  it("quán không còn (404) lúc quyết định: trang thành 'Không tìm thấy quán này'", async () => {
    const { server } = await renderAdmin(PAGE, [ready()])
    await click(button("Duyệt hồ sơ"))
    server.restaurants.length = 0
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    expect(screen.getByText("Không tìm thấy quán này")).toBeTruthy()
  })
})

describe("kết quả không rõ trong hộp thoại", () => {
  it.each([
    ["mất mạng", { networkError: true } as const, NETWORK],
    ["hết giờ chờ", { timeout: true } as const, "Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả."],
    ["503", failure(503, "DOWN"), "Hệ thống đang bận, vui lòng thử lại sau"],
  ])("%s, máy chủ chưa nhận: giữ hộp và lý do, tải lại, không tự gửi lại; bấm lại thì xong", async (_name, reply, text) => {
    const { writes, mock } = await renderAdmin(PAGE, [ready()], (serve) => [
      { method: "POST", url: /reject$/, respond: (request, nth) => (nth === 1 ? reply : serve(request)) },
    ])
    await openReject("Từ chối hồ sơ", "Sai địa chỉ")
    await click(inDialog().getByRole("button", { name: "Từ chối hồ sơ" }))
    await advance(20_000)
    expect(inDialog().getByRole("alert").textContent).toBe(text)
    expect(reasonBox().value).toBe("Sai địa chỉ")
    expect(writes()).toHaveLength(1)
    expect(mock.count("GET", restaurantUrl(7))).toBeGreaterThan(1)
    await click(inDialog().getByRole("button", { name: "Từ chối hồ sơ" }))
    expect(writes()).toHaveLength(2)
    expect(alerts()).toEqual(["Đã từ chối hồ sơ Bún Bò Cô Ba."])
  })

  it("tải lại cũng lỗi: hộp vẫn mở, vẫn giữ lý do", async () => {
    await renderAdmin(PAGE, [ready()], (serve) => [
      { method: "POST", url: /reject$/, respond: { networkError: true } },
      { method: "GET", url: restaurantUrl(7), respond: (request, nth) => (nth === 1 ? serve(request) : { networkError: true }) },
    ])
    await openReject("Từ chối hồ sơ", "Sai địa chỉ")
    await click(inDialog().getByRole("button", { name: "Từ chối hồ sơ" }))
    await advance(100)
    expect(inDialog().getByRole("alert").textContent).toBe(NETWORK)
    expect(reasonBox().value).toBe("Sai địa chỉ")
  })

  it("máy chủ đã nhận: tải lại thấy đã xong thì đóng hộp và hiện trạng thái mới", async () => {
    const { writes } = await renderAdmin(PAGE, [ready()], (serve) => [
      {
        method: "POST",
        url: /approve$/,
        respond: (request) => {
          serve(request)
          return { networkError: true }
        },
      },
    ])
    await click(button("Duyệt hồ sơ"))
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    await advance(100)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Đã duyệt hồ sơ Bún Bò Cô Ba."])
    expect(decision().getByText(/^Đã duyệt lúc/)).toBeTruthy()
    expect(writes()).toHaveLength(1)
  })

  it("bấm lại trước khi tải lại xong, máy chủ trả ALREADY_PROCESSED do chính lần đầu: báo xong việc", async () => {
    const { writes } = await renderAdmin(PAGE, [ready()], (serve) => [
      {
        method: "POST",
        url: /approve$/,
        respond: (request, nth) => {
          const reply = serve(request)
          return nth === 1 ? { networkError: true } : reply
        },
      },
      {
        method: "GET",
        url: restaurantUrl(7),
        respond: async (request, nth) => {
          if (nth > 1) await wait(1_000)
          return serve(request)
        },
      },
    ])
    await click(button("Duyệt hồ sơ"))
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    await advance(1_100)
    expect(writes()).toHaveLength(2)
    expect(alerts()).toEqual(["Đã duyệt hồ sơ Bún Bò Cô Ba."])
  })
})

describe("hỏi lại định kỳ", () => {
  it("hồ sơ đổi ở nơi khác lúc hộp đang mở: đóng hộp và báo", async () => {
    const { server, writes } = await renderAdmin(PAGE, [ready()])
    await openReject("Từ chối hồ sơ", "Đang gõ dở")
    server.handle("POST", `${restaurantUrl(7)}/approve`, {}, undefined, OTHER_ADMIN_ID)
    await advance(15_100)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([MOVED])
    expect(writes()).toEqual([])
  })

  it("việc khác của hồ sơ đổi thì hộp vẫn mở, giữ lý do", async () => {
    const { server } = await renderAdmin(PAGE, [profile([license(71), safety(72)])])
    await openReject(/^Từ chối giấy Giấy phép/, "Mờ")
    server.handle("POST", documentUrl(7, 72, "approve"), {}, undefined, OTHER_ADMIN_ID)
    await advance(15_100)
    expect(reasonBox().value).toBe("Mờ")
  })

  it("lượt đọc bắt đầu trước khi máy chủ lưu mà về muộn không ghi đè trạng thái mới", async () => {
    await renderAdmin(PAGE, [profile([license(71), safety(72, { status: "APPROVED" })])], (serve) => [
      {
        method: "GET",
        url: restaurantUrl(7),
        respond: async (request, nth) => {
          const reply = serve(request)
          if (nth === 2) await wait(2_000)
          return reply
        },
      },
    ])
    await advance(15_000)
    await click(button(/^Duyệt giấy/))
    await advance(3_000)
    expect(decision().getByText("Hai giấy đã duyệt. Có thể duyệt hồ sơ.")).toBeTruthy()
  })

  it("lượt đọc chen vào lúc đang gửi quyết định hồ sơ, về muộn, không ghi đè kết quả", async () => {
    await renderAdmin(PAGE, [ready()], (serve) => [
      {
        method: "GET",
        url: restaurantUrl(7),
        respond: async (request, nth) => {
          const reply = serve(request)
          if (nth === 2) await wait(3_000)
          return reply
        },
      },
      {
        method: "POST",
        url: /approve$/,
        respond: async (request) => {
          await wait(1_000)
          return serve(request)
        },
      },
    ])
    await advance(14_500)
    await click(button("Duyệt hồ sơ"))
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    await advance(1_100)
    expect(decision().getByText(/^Đã duyệt lúc/)).toBeTruthy()
    await advance(5_000)
    expect(decision().getByText(/^Đã duyệt lúc/)).toBeTruthy()
  })

  it("hồ sơ hết việc mà lần hỏi lại bị lỗi: tự thử lại như đã hứa", async () => {
    await renderAdmin(PAGE, [openRestaurant(7)], (serve) => [
      { method: "GET", url: restaurantUrl(7), respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(screen.getByText("Chưa cập nhật được hồ sơ, sẽ tự thử lại.")).toBeTruthy()
    await advance(15_100)
    expect(screen.queryByText("Chưa cập nhật được hồ sơ, sẽ tự thử lại.")).toBeNull()
  })

  it.each([
    ["đang chờ duyệt", ready(), 2],
    ["đã duyệt, có giấy chờ", openRestaurant(7, license(79)), 2],
    ["đã duyệt, hết việc", openRestaurant(7), 1],
  ])("hồ sơ %s: sau 15 giây đã hỏi %#", async (_name, restaurant, calls) => {
    const { mock } = await renderAdmin(PAGE, [restaurant])
    await advance(15_100)
    expect(mock.count("GET", restaurantUrl(7))).toBe(calls)
    act(() => focusManager.setFocused(false))
    await advance(60_000)
    expect(mock.count("GET", restaurantUrl(7))).toBe(calls)
  })

  it("quyết định xong về danh sách: không hiện lại số và dòng cũ", async () => {
    const { router, mock } = await renderAdmin(LIST, [ready(), newProfile(8)])
    await act(() => router.navigate(PAGE))
    await advance(50)
    await click(button("Duyệt hồ sơ"))
    await click(inDialog().getByRole("button", { name: "Duyệt hồ sơ" }))
    expect(headerCount()).toBe(1)
    await act(() => router.navigate(LIST))
    expect(headerCount()).toBe(1)
    expect(screen.queryByText("Bún Bò Cô Ba")).toBeNull()
    await advance(50)
    expect(screen.getAllByRole("link", { name: /^Xét duyệt/ })).toHaveLength(1)
    expect(mock.count("GET", PROFILES_URL)).toBeGreaterThan(2)
  })
})
