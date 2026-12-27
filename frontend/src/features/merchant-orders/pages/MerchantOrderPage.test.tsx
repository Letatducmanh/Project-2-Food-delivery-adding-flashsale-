import { onlineManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { detail, step } from "@/features/merchant-orders/testData"
import type { OrderDetail } from "@/features/orders/api/types"
import {
  advance,
  click,
  failure,
  ok,
  orderUrl,
  PENDING_URL,
  renderMerchant,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { Scenario } from "@/test/mockAdapter"

const URL_41 = "/nha-hang/don-hang/41"
const get = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: orderUrl(41), respond })
const post = (name: string, respond: Scenario["respond"]): Scenario => ({ method: "POST", url: `${orderUrl(41)}/${name}`, respond })
const show = (order: OrderDetail) => renderMerchant(URL_41, [get(ok(order))])
const actionCard = () => within(screen.getByRole("region", { name: "Việc cần làm" }))
const button = (name: string) => screen.getByRole<HTMLButtonElement>("button", { name })
const vnpay = { paymentMethod: "VNPAY", paymentStatus: "PAID" } as const

beforeEach(startMerchantSession)
afterEach(() => {
  onlineManager.setOnline(true)
  stopMerchantSession()
})

describe("thẻ hành động theo trạng thái", () => {
  it("PENDING_CONFIRMATION: đồng hồ, hai nút", async () => {
    await show(detail(41, "PENDING_CONFIRMATION", { confirmRemainingSeconds: 250 }))
    expect(actionCard().getByText("04:10")).toBeTruthy()
    expect(actionCard().getByText("Còn lại để xác nhận. Quá hạn, đơn sẽ tự hủy.")).toBeTruthy()
    expect(button("Từ chối đơn").disabled).toBe(false)
    expect(button("Xác nhận đơn").disabled).toBe(false)
  })

  it("PENDING_CONFIRMATION về 0: đổi câu, hai nút vẫn bấm được", async () => {
    await show(detail(41, "PENDING_CONFIRMATION", { confirmRemainingSeconds: 0 }))
    expect(actionCard().getByText("Đã quá hạn. Đơn sắp tự hủy.")).toBeTruthy()
    expect(button("Từ chối đơn").disabled).toBe(false)
    expect(button("Xác nhận đơn").disabled).toBe(false)
  })

  it.each([
    ["CONFIRMED", "Bắt đầu chuẩn bị"],
    ["PREPARING", "Giao hàng"],
    ["DELIVERING", "Hoàn tất"],
  ] as const)("%s: một nút '%s'", async (status, label) => {
    await show(detail(41, status))
    expect(actionCard().getAllByRole("button").map((element) => element.textContent)).toEqual([label])
  })

  it("COMPLETED: câu và giờ, không nút", async () => {
    await show(detail(41, "COMPLETED", { paymentStatus: "PAID" }))
    expect(actionCard().getByText("Đơn đã hoàn tất")).toBeTruthy()
    expect(actionCard().getByText("28/12/2026 12:40")).toBeTruthy()
    expect(actionCard().queryByRole("button")).toBeNull()
    expect(screen.getByText("COD · đã thu tiền")).toBeTruthy()
  })

  it("PENDING_PAYMENT: chưa cần xử lý, không nút", async () => {
    await show(detail(41, "PENDING_PAYMENT", { paymentMethod: "VNPAY" }))
    expect(actionCard().getByText("Khách chưa thanh toán. Đơn chưa cần xử lý.")).toBeTruthy()
    expect(actionCard().queryByRole("button")).toBeNull()
  })

  it.each([
    ["CUSTOMER_CANCELLED", "Khách đã hủy đơn"],
    ["RESTAURANT_REJECTED", "Bạn đã từ chối đơn"],
    ["CONFIRMATION_TIMEOUT", "Quá hạn xác nhận"],
  ] as const)("CANCELLED %s: '%s', ghi chú, giờ; đơn COD không nói hoàn tiền", async (cancelReason, label) => {
    await show(detail(41, "CANCELLED", { cancelReason, cancelNote: "Hết cá lóc" }))
    expect(actionCard().getByText(label)).toBeTruthy()
    expect(actionCard().getByText(/Hết cá lóc/)).toBeTruthy()
    expect(actionCard().getByText("28/12/2026 12:00")).toBeTruthy()
    expect(screen.queryByText(/hoàn tiền/i)).toBeNull()
  })

  it("CANCELLED VNPay: hỏi tiếp tới REFUNDED rồi dừng", async () => {
    const cancelled = (paymentStatus: "PAID" | "REFUNDED") => detail(41, "CANCELLED", { paymentMethod: "VNPAY", paymentStatus, cancelReason: "RESTAURANT_REJECTED" })
    const { mock } = await renderMerchant(URL_41, [get((_request, nth) => ok(cancelled(nth < 3 ? "PAID" : "REFUNDED")))])
    expect(actionCard().getByText("Đang hoàn tiền cho khách")).toBeTruthy()
    await advance(10_100)
    expect(actionCard().getByText("Đã hoàn tiền cho khách")).toBeTruthy()
    expect(mock.count("GET", orderUrl(41))).toBe(3)
    await advance(30_000)
    expect(mock.count("GET", orderUrl(41))).toBe(3)
  })
})

describe("nội dung đơn", () => {
  it.each([
    ["PENDING_PAYMENT", "Món cần làm"],
    ["PENDING_CONFIRMATION", "Món cần làm"],
    ["CONFIRMED", "Món cần làm"],
    ["PREPARING", "Món cần làm"],
    ["DELIVERING", "Món cần làm"],
    ["COMPLETED", "Món trong đơn"],
    ["CANCELLED", "Món trong đơn"],
  ] as const)("%s: tiêu đề thẻ món là '%s'", async (status, title) => {
    await show(detail(41, status))
    expect(screen.getAllByRole("heading", { name: /^Món / }).map((heading) => heading.textContent)).toEqual([title])
  })

  it("COD đã hủy: dòng thanh toán chỉ ghi 'COD', không nói thu tiền", async () => {
    await show(detail(41, "CANCELLED", { cancelReason: "RESTAURANT_REJECTED" }))
    expect(screen.getByText("COD")).toBeTruthy()
    expect(screen.queryByText(/thu tiền/)).toBeNull()
  })

  it("món, ghi chú món, tiền máy chủ trả, giao tới, thanh toán COD", async () => {
    await show(detail(41, "CONFIRMED", { delivery: { street: "Số 1 Đại Cồ Việt", ward: "Phường Bạch Mai", province: "Hà Nội", note: "gọi trước khi tới" } }))
    const dishes = within(screen.getByRole("region", { name: "Món cần làm" }))
    expect(dishes.getByText("Cơm niêu cá kho tộ")).toBeTruthy()
    expect(dishes.getByText("Ghi chú: ít cay").className).toContain("bg-tone-warning")
    expect(dishes.getByText("COD · thu tiền khi giao")).toBeTruthy()
    expect(dishes.getByText("105.000₫")).toBeTruthy()
    const address = within(screen.getByRole("region", { name: "Giao tới" }))
    expect(address.getByText("Trần Minh Khang")).toBeTruthy()
    expect(address.getByText("Số 1 Đại Cồ Việt, Phường Bạch Mai, Hà Nội")).toBeTruthy()
    expect(address.getByText("Ghi chú: gọi trước khi tới")).toBeTruthy()
  })

  it("VNPay: huy hiệu tình trạng tiền của đơn; lịch sử theo timeline", async () => {
    await show(
      detail(41, "PENDING_CONFIRMATION", {
        ...vnpay,
        timeline: [
          step(null, "PENDING_PAYMENT", "2026-12-28T04:52:00Z"),
          step("PENDING_PAYMENT", "PENDING_CONFIRMATION", "2026-12-28T04:53:00Z"),
        ],
      })
    )
    const badge = within(screen.getByRole("region", { name: "Món cần làm" })).getByText("Đã thanh toán")
    expect(badge.getAttribute("data-slot")).toBe("badge")
    const rows = within(screen.getByRole("region", { name: "Lịch sử" })).getAllByRole("listitem")
    expect(rows.map((row) => row.textContent)).toEqual(["Đặt đơn11:52", "Đã thanh toán11:53", "Chờ quán xác nhận"])
    expect(rows[2]!.getAttribute("aria-current")).toBe("step")
  })

  it.each([
    ["PENDING_CONFIRMATION", "/nha-hang/don-hang"],
    ["PREPARING", "/nha-hang/don-hang?the=dang-xu-ly"],
  ] as const)("đường dẫn nhỏ của đơn %s quay về đúng thẻ", async (status, href) => {
    await show(detail(41, status))
    expect(within(screen.getByRole("navigation", { name: "Đường dẫn" })).getByRole("link").getAttribute("href")).toBe(href)
  })
})

describe("không tìm thấy và lỗi tải", () => {
  it.each([
    [404, "ORDER_NOT_FOUND"],
    [403, "FORBIDDEN"],
  ])("%i %s: cùng một câu, nút về danh sách, không hỏi lại", async (status, code) => {
    const { mock } = await renderMerchant(URL_41, [get(failure(status, code))])
    expect(screen.getByText("Không tìm thấy đơn này trong quán của bạn.")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Về danh sách đơn" }).getAttribute("href")).toBe("/nha-hang/don-hang")
    await advance(15_000)
    expect(mock.count("GET", orderUrl(41))).toBe(1)
  })

  it.each(["abc", "0", "1.5", "9007199254740992"])("mã '%s' sai dạng: không gọi API đơn", async (raw) => {
    const { mock } = await renderMerchant(`/nha-hang/don-hang/${raw}`)
    expect(screen.getByText("Không tìm thấy đơn này trong quán của bạn.")).toBeTruthy()
    expect(mock.calls.filter((call) => call.url.includes("/merchant/orders/"))).toEqual([])
  })

  it("lỗi tải có 'Thử lại'; lỗi khi đã có dữ liệu thì giữ đơn", async () => {
    await renderMerchant(URL_41, [get((_request, nth) => (nth === 2 ? ok(detail(41, "CONFIRMED")) : failure(503, "DOWN")))])
    await click(button("Thử lại"))
    expect(button("Bắt đầu chuẩn bị")).toBeTruthy()
    await advance(5_100)
    expect(button("Bắt đầu chuẩn bị")).toBeTruthy()
    expect(screen.getByText("Chưa cập nhật được đơn, sẽ tự thử lại.")).toBeTruthy()
  })
})

describe("xác nhận đơn", () => {
  it("bấm là gửi; bấm đúp không nhảy sang bước sau", async () => {
    let status: OrderDetail["status"] = "PENDING_CONFIRMATION"
    const { mock } = await renderMerchant(URL_41, [
      get(() => ok(detail(41, status))),
      post("confirm", () => {
        status = "CONFIRMED"
        return ok(detail(41, "CONFIRMED"))
      }),
      post("start-preparing", ok(detail(41, "PREPARING"))),
    ])
    const confirm = button("Xác nhận đơn")
    fireEvent.click(confirm)
    fireEvent.click(confirm)
    await advance(50)
    await click(button("Bắt đầu chuẩn bị"))
    expect(button("Bắt đầu chuẩn bị").disabled).toBe(true)
    expect(mock.calls.filter((call) => call.method === "POST").map((call) => call.url)).toEqual([`${orderUrl(41)}/confirm`])
    await advance(1_000)
    expect(button("Bắt đầu chuẩn bị").disabled).toBe(false)
  })

  it.each([
    ["lượt hỏi chạy trước khi bấm", 5_000, 0],
    ["lượt hỏi chạy trong lúc đang gửi", 4_000, 2_000],
  ])("%s, về muộn với trạng thái cũ: không ghi đè", async (_name, clickAt, postTakes) => {
    let status: OrderDetail["status"] = "PENDING_CONFIRMATION"
    await renderMerchant(URL_41, [
      get(async (_request, nth) => {
        const seen = status
        if (nth === 2) await wait(4_000)
        return ok(detail(41, seen))
      }),
      post("confirm", async () => {
        if (postTakes > 0) await wait(postTakes)
        status = "CONFIRMED"
        return ok(detail(41, "CONFIRMED"))
      }),
    ])
    await advance(clickAt)
    await click(button("Xác nhận đơn"))
    await advance(postTakes)
    for (let i = 0; i < 12; i++) {
      expect(screen.queryByRole("button", { name: "Xác nhận đơn" })).toBeNull()
      expect(button("Bắt đầu chuẩn bị")).toBeTruthy()
      await advance(500)
    }
  })

  it("trình duyệt ngoại tuyến: báo lỗi, bấm lại được, có mạng lại không tự gửi", async () => {
    const { mock } = await renderMerchant(URL_41, [
      get(ok(detail(41, "PENDING_CONFIRMATION"))),
      post("confirm", () => (onlineManager.isOnline() ? ok(detail(41, "CONFIRMED")) : { networkError: true })),
    ])
    act(() => onlineManager.setOnline(false))
    await click(button("Xác nhận đơn"))
    expect(screen.getByRole("alert").textContent).toContain("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
    expect(button("Xác nhận đơn").disabled).toBe(false)
    act(() => onlineManager.setOnline(true))
    await advance(20_000)
    expect(mock.count("POST", `${orderUrl(41)}/confirm`)).toBe(1)
    expect(button("Xác nhận đơn")).toBeTruthy()
  })

  it("409 vì tab khác đã xác nhận: nút bước sau hiện đúng chỗ vừa bấm nên cũng khóa 1 giây", async () => {
    let status: OrderDetail["status"] = "PENDING_CONFIRMATION"
    const { mock } = await renderMerchant(URL_41, [
      get(() => ok(detail(41, status))),
      post("confirm", () => {
        status = "CONFIRMED"
        return failure(409, "INVALID_STATUS_TRANSITION", { details: { currentStatus: "CONFIRMED" } })
      }),
    ])
    await click(button("Xác nhận đơn"))
    await click(button("Bắt đầu chuẩn bị"))
    expect(button("Bắt đầu chuẩn bị").disabled).toBe(true)
    expect(mock.calls.filter((call) => call.method === "POST")).toHaveLength(1)
    await advance(1_000)
    expect(button("Bắt đầu chuẩn bị").disabled).toBe(false)
  })

  it("409 đơn vừa tự hủy: câu thông tin, đơn tải lại thành đã hủy", async () => {
    let status: OrderDetail["status"] = "PENDING_CONFIRMATION"
    await renderMerchant(URL_41, [
      get(() => ok(detail(41, status, { cancelReason: status === "CANCELLED" ? "CONFIRMATION_TIMEOUT" : null }))),
      post("confirm", () => {
        status = "CANCELLED"
        return failure(409, "INVALID_STATUS_TRANSITION", { details: { currentStatus: "CANCELLED" } })
      }),
    ])
    await click(button("Xác nhận đơn"))
    expect(screen.getByText("Đơn này đã bị hủy nên không thao tác được nữa.").closest('[data-slot="alert"]')?.getAttribute("role")).toBe("status")
    expect(actionCard().getByText("Quá hạn xác nhận")).toBeTruthy()
  })

  it("đơn tự hủy khi đang mở: lần hỏi lại kế tiếp đổi thẻ hành động", async () => {
    await renderMerchant(URL_41, [
      get((_request, nth) => ok(nth === 1 ? detail(41, "PENDING_CONFIRMATION", { confirmRemainingSeconds: 2 }) : detail(41, "CANCELLED", { cancelReason: "CONFIRMATION_TIMEOUT" }))),
    ])
    await advance(2_500)
    expect(actionCard().getByText("Đã quá hạn. Đơn sắp tự hủy.")).toBeTruthy()
    await advance(2_600)
    expect(actionCard().getByText("Quá hạn xác nhận")).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Xác nhận đơn" })).toBeNull()
  })
})

describe("từ chối đơn", () => {
  const open = async (order: OrderDetail, scenarios: Scenario[] = []) => {
    const harness = await renderMerchant(URL_41, [...scenarios, get(ok(order))])
    await click(button("Từ chối đơn"))
    return { ...harness, dialog: within(screen.getByRole("alertdialog")) }
  }
  const type = (value: string) => fireEvent.change(screen.getByRole("textbox"), { target: { value } })
  const submit = () => within(screen.getByRole("alertdialog")).getByRole<HTMLButtonElement>("button", { name: "Từ chối đơn" })

  it("COD: không nói tới hoàn tiền", async () => {
    const { dialog } = await open(detail(41, "PENDING_CONFIRMATION"))
    expect(dialog.getByText("Từ chối đơn DH41?")).toBeTruthy()
    expect(dialog.getByText("Khách chưa trả tiền cho đơn này. Khách sẽ thấy lý do bạn nhập. Không thể hoàn tác.")).toBeTruthy()
    expect(dialog.queryByText(/hoàn tiền/)).toBeNull()
  })

  it("VNPay đã trả: nói rõ số tiền và việc hoàn tiền", async () => {
    const { dialog } = await open(detail(41, "PENDING_CONFIRMATION", vnpay))
    expect(
      dialog.getByText(
        "Khách đã thanh toán 105.000₫. Hệ thống sẽ hoàn tiền cho khách sau khi bạn từ chối. Khách sẽ thấy lý do bạn nhập. Không thể hoàn tác."
      )
    ).toBeTruthy()
  })

  it("trống, toàn khoảng trắng, quá 255: khóa; hợp lệ thì gửi thân đã cắt khoảng trắng", async () => {
    let status: OrderDetail["status"] = "PENDING_CONFIRMATION"
    const { mock } = await renderMerchant(URL_41, [
      get(() => ok(detail(41, status, { cancelReason: status === "CANCELLED" ? "RESTAURANT_REJECTED" : null }))),
      post("reject", () => {
        status = "CANCELLED"
        return ok(detail(41, "CANCELLED", { cancelReason: "RESTAURANT_REJECTED", cancelNote: "Hết cá lóc" }))
      }),
    ])
    await click(button("Từ chối đơn"))
    expect(submit().disabled).toBe(true)
    type("   ")
    expect(submit().disabled).toBe(true)
    type("a".repeat(256))
    expect(submit().disabled).toBe(true)
    type("  Hết cá lóc  ")
    await click(submit())
    expect(mock.calls.filter((call) => call.method === "POST").map((call) => [call.url, call.body])).toEqual([
      [`${orderUrl(41)}/reject`, { reason: "Hết cá lóc" }],
    ])
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(actionCard().getByText("Bạn đã từ chối đơn")).toBeTruthy()
    expect(screen.queryByText(/không thao tác được nữa/)).toBeNull()
  })

  it.each([
    [{ networkError: true } as const, "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."],
    [failure(400, "VALIDATION_ERROR", { errors: [{ field: "reason", message: "Lý do từ 1 đến 255 ký tự" }] }), "Lý do từ 1 đến 255 ký tự"],
  ])("lỗi hiện trong hộp thoại, giữ lý do đã nhập (%#)", async (reply, text) => {
    await open(detail(41, "PENDING_CONFIRMATION"), [post("reject", reply)])
    type("Hết cá lóc")
    await click(submit())
    expect(within(screen.getByRole("alertdialog")).getByText(text)).toBeTruthy()
    expect(screen.getByRole<HTMLTextAreaElement>("textbox").value).toBe("Hết cá lóc")
    expect(submit().disabled).toBe(false)
  })

  it("409: đóng hộp thoại và báo câu", async () => {
    await open(detail(41, "PENDING_CONFIRMATION"), [
      post("reject", failure(409, "INVALID_STATUS_TRANSITION", { details: { currentStatus: "CONFIRMED" } })),
    ])
    type("Hết cá lóc")
    await click(submit())
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.getByText('Đơn đã ở trạng thái "Quán đã xác nhận".')).toBeTruthy()
  })

  it("đơn tự hủy khi hộp thoại đang mở: đóng và báo câu, không gửi gì", async () => {
    const { mock } = await renderMerchant(URL_41, [
      get((_request, nth) => ok(detail(41, nth === 1 ? "PENDING_CONFIRMATION" : "CANCELLED", { cancelReason: nth === 1 ? null : "CONFIRMATION_TIMEOUT" }))),
    ])
    await click(button("Từ chối đơn"))
    type("Hết cá lóc")
    await advance(5_100)
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.getByText("Đơn này đã bị hủy nên không thao tác được nữa.")).toBeTruthy()
    expect(mock.calls.some((call) => call.method === "POST")).toBe(false)
  })
})

describe("hoàn tất ở chi tiết", () => {
  it("qua hộp thoại; xong thì danh sách bị làm mất hiệu lực", async () => {
    let status: OrderDetail["status"] = "DELIVERING"
    const { mock, router } = await renderMerchant(URL_41, [
      get(() => ok(detail(41, status))),
      post("complete", () => {
        status = "COMPLETED"
        return ok(detail(41, "COMPLETED", { paymentStatus: "PAID" }))
      }),
    ])
    await click(button("Hoàn tất"))
    expect(mock.calls.some((call) => call.method === "POST")).toBe(false)
    await click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "Hoàn tất" }))
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(actionCard().getByText("Đơn đã hoàn tất")).toBeTruthy()
    await router.navigate("/nha-hang/don-hang")
    await advance(50)
    expect(mock.count("GET", PENDING_URL)).toBe(1)
  })
})
