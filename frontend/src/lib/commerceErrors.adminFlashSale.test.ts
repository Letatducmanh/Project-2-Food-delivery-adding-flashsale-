import { describe, expect, it } from "vitest"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, messageFor } from "@/lib/errors"

// 018 lượt 3: phiên Flash Sale (specs/013-fs-phien/contracts) và hoàn tiền (specs/011 contracts/payment-api.md mục 7).

const httpErr = (status: number, code: string, extra: { fieldErrors?: Record<string, string>; details?: Record<string, unknown> } = {}) =>
  new ApiError({ kind: "http", status, code, message: messageFor({ kind: "http", status, code }), ...extra })
const lost = (kind: "network" | "timeout") => new ApiError({ kind, message: messageFor({ kind }) })

describe("commerceErrorMessage – adminFlashSale", () => {
  it.each([
    [409, "VERSION_CONFLICT", "Phiên vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."],
    [409, "SESSION_NOT_SCHEDULED", "Phiên không còn ở trạng thái sắp diễn ra nên không làm được việc này."],
    [404, "SESSION_NOT_FOUND", "Không tìm thấy phiên này."],
    [409, "ITEM_ALREADY_REVIEWED", "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."],
    [404, "ITEM_NOT_FOUND", "Không tìm thấy đăng ký này."],
    [500, "INTERNAL_ERROR", "Hệ thống đang bận, vui lòng thử lại sau"],
  ])("%i %s", (status, code, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "adminFlashSale")).toBe(expected)
  })

  it("SESSION_OVERLAP nêu phiên bị chồng, giờ Việt Nam", () => {
    const overlapping = { id: 5, name: "Flash Sale tối 18h", startAt: "2026-12-28T11:00:00Z", endAt: "2026-12-28T12:00:00Z" }
    expect(commerceErrorMessage(httpErr(409, "SESSION_OVERLAP", { details: { overlapping } }), "adminFlashSale")).toBe(
      "Khung giờ trùng với phiên Flash Sale tối 18h (18:00 – 19:00, 28/12/2026)."
    )
  })

  it.each([undefined, { overlapping: { id: 5 } }])("SESSION_OVERLAP không có details dùng được: %j", (details) => {
    expect(commerceErrorMessage(httpErr(409, "SESSION_OVERLAP", { details }), "adminFlashSale")).toBe("Khung giờ trùng với phiên khác.")
  })

  it("lý do sai lấy câu của máy chủ", () => {
    expect(commerceErrorMessage(httpErr(400, "VALIDATION_ERROR", { fieldErrors: { reason: "Lý do hủy phải từ 1 đến 255 ký tự" } }), "adminFlashSale")).toBe(
      "Lý do hủy phải từ 1 đến 255 ký tự"
    )
  })

  it.each(["network", "timeout"] as const)("%s như hai lượt trước", (kind) => {
    expect(commerceErrorMessage(lost(kind), "adminFlashSale")).toBe(commerceErrorMessage(lost(kind), "adminDish"))
  })
})

describe("commerceErrorMessage – adminRefund", () => {
  const UNCLEAR = "Chưa rõ kết quả. Kiểm tra lại danh sách trước khi bấm lần nữa."

  it.each([
    [{ currentStatus: "SUCCESS" }, "Đơn này đã được hoàn tiền."],
    [{ currentStatus: "PENDING" }, "Đơn này đang được hoàn tiền."],
    [undefined, "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."],
  ])("REFUND_NOT_FAILED %j", (details, expected) => {
    expect(commerceErrorMessage(httpErr(409, "REFUND_NOT_FAILED", { details }), "adminRefund")).toBe(expected)
  })

  it("REFUND_NOT_FOUND", () => {
    expect(commerceErrorMessage(httpErr(404, "REFUND_NOT_FOUND"), "adminRefund")).toBe("Không tìm thấy lệnh hoàn này.")
  })

  it("mất mạng, hết giờ chờ, máy chủ lỗi: chưa rõ, không nói là thất bại", () => {
    expect(commerceErrorMessage(lost("network"), "adminRefund")).toBe(UNCLEAR)
    expect(commerceErrorMessage(lost("timeout"), "adminRefund")).toBe(UNCLEAR)
    expect(commerceErrorMessage(httpErr(504, "GATEWAY_TIMEOUT"), "adminRefund")).toBe(UNCLEAR)
  })

  it("bấm quá nhanh thì lệnh chưa chạy", () => {
    expect(commerceErrorMessage(httpErr(429, "TOO_MANY_REQUESTS"), "adminRefund")).toBe("Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút")
  })
})

it.each(["SESSION_OVERLAP", "VERSION_CONFLICT", "ITEM_ALREADY_REVIEWED", "REFUND_NOT_FAILED", "REFUND_NOT_FOUND"])("%s là mã đã biết", (code) => {
  expect(commerceErrorMessage(httpErr(409, code), "flashSale")).not.toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
})
