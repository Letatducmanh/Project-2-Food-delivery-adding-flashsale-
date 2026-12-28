import { describe, expect, it } from "vitest"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, messageFor } from "@/lib/errors"

// 018 lượt 1: quản trị viên duyệt nhà hàng (specs/004-nha-hang/contracts/restaurant-api.md mục 9 đến 17).

const httpErr = (status: number, code: string, fieldErrors: Record<string, string> = {}) =>
  new ApiError({ kind: "http", status, code, message: messageFor({ kind: "http", status, code }), fieldErrors })

describe("commerceErrorMessage – adminRestaurant", () => {
  it.each([
    [409, "ALREADY_PROCESSED", "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."],
    [409, "RESTAURANT_STATE_INVALID", "Hồ sơ đang bị từ chối. Chờ chủ quán gửi lại rồi mới xử lý giấy được."],
    [409, "DOCUMENTS_NOT_APPROVED", "Còn giấy chưa được duyệt nên chưa duyệt được hồ sơ."],
    [404, "RESTAURANT_NOT_FOUND", "Không tìm thấy quán này."],
    [404, "DOCUMENT_NOT_FOUND", "Không tìm thấy giấy này."],
    [500, "DOCUMENT_FILE_MISSING", "Không đọc được tệp này."],
    [500, "INTERNAL_ERROR", "Hệ thống đang bận, vui lòng thử lại sau"],
  ])("%i %s", (status, code, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "adminRestaurant")).toBe(expected)
  })

  it("lý do sai lấy câu của máy chủ ở trường reason", () => {
    const error = httpErr(400, "VALIDATION_ERROR", { khac: "Câu khác", reason: "Lý do là bắt buộc" })
    expect(commerceErrorMessage(error, "adminRestaurant")).toBe("Lý do là bắt buộc")
  })

  it("mất mạng, hết giờ chờ như khu chủ quán", () => {
    for (const kind of ["network", "timeout"] as const) {
      const error = new ApiError({ kind, message: messageFor({ kind }) })
      expect(commerceErrorMessage(error, "adminRestaurant")).toBe(commerceErrorMessage(error, "merchantRestaurant"))
    }
  })

  it.each(["ALREADY_PROCESSED", "DOCUMENTS_NOT_APPROVED"])("%s là mã đã biết", (code) => {
    expect(commerceErrorMessage(httpErr(409, code), "flashSale")).not.toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
  })
})
