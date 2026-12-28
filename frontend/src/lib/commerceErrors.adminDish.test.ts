import { describe, expect, it } from "vitest"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, messageFor } from "@/lib/errors"

// 018 lượt 2: quản trị viên duyệt và gỡ món (specs/005-thuc-don/contracts/admin-dish-api.md mục 7).

const httpErr = (status: number, code: string, fieldErrors: Record<string, string> = {}) =>
  new ApiError({ kind: "http", status, code, message: messageFor({ kind: "http", status, code }), fieldErrors })

describe("commerceErrorMessage – adminDish", () => {
  it.each([
    [409, "ALREADY_PROCESSED", "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."],
    [409, "DISH_STATE_INVALID", "Chỉ gỡ được món đã duyệt."],
    [404, "DISH_NOT_FOUND", "Không tìm thấy món này. Món có thể đã bị chủ quán xóa."],
    [404, "RESTAURANT_NOT_FOUND", "Không tìm thấy quán này."],
    [500, "IMAGE_FILE_MISSING", "Không đọc được ảnh món này."],
    [500, "INTERNAL_ERROR", "Hệ thống đang bận, vui lòng thử lại sau"],
  ])("%i %s", (status, code, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "adminDish")).toBe(expected)
  })

  it("lý do sai lấy câu của máy chủ ở trường reason", () => {
    const error = httpErr(400, "VALIDATION_ERROR", { khac: "Câu khác", reason: "Lý do là bắt buộc" })
    expect(commerceErrorMessage(error, "adminDish")).toBe("Lý do là bắt buộc")
  })

  it("mất mạng, hết giờ chờ như duyệt nhà hàng", () => {
    for (const kind of ["network", "timeout"] as const) {
      const error = new ApiError({ kind, message: messageFor({ kind }) })
      expect(commerceErrorMessage(error, "adminDish")).toBe(commerceErrorMessage(error, "adminRestaurant"))
    }
  })

  it.each(["DISH_STATE_INVALID", "IMAGE_FILE_MISSING"])("%s là mã đã biết", (code) => {
    expect(commerceErrorMessage(httpErr(409, code), "flashSale")).not.toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
  })
})
