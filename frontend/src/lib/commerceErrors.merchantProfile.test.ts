import { describe, expect, it } from "vitest"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, messageFor } from "@/lib/errors"

// 017 lượt 4: hồ sơ quán (specs/004-nha-hang/contracts/restaurant-api.md, specs/007-anh-mo-ta-quan/contracts).

const httpErr = (status: number, code: string, fieldErrors: Record<string, string> = {}) =>
  new ApiError({ kind: "http", status, code, message: messageFor({ kind: "http", status, code }), fieldErrors })

describe("commerceErrorMessage – hồ sơ quán", () => {
  it.each([
    [409, "STALE_VERSION", "Hồ sơ vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."],
    [409, "RESTAURANT_LOCKED", "Hồ sơ đang chờ duyệt nên chưa sửa được."],
    [409, "DOCUMENT_LOCKED", "Giấy này đã được duyệt, không cần nộp lại."],
    [409, "DOCUMENTS_REJECTED", "Còn giấy bị từ chối. Thay giấy rồi gửi lại."],
    [409, "RESTAURANT_STATE_INVALID", "Hồ sơ vừa đổi trạng thái."],
    [404, "DOCUMENT_NOT_FOUND", "Không tìm thấy giấy này."],
    [404, "RESTAURANT_NOT_FOUND", "Bạn chưa khai hồ sơ quán."],
    [500, "DOCUMENT_FILE_MISSING", "Không đọc được tệp này."],
    [413, "PAYLOAD_TOO_LARGE", "Tệp quá lớn. Chọn tệp tối đa 10 MB."],
  ])("%i %s", (status, code, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "merchantProfile")).toBe(expected)
  })

  it("logo, ảnh bìa: chỉ khác câu quá dung lượng", () => {
    expect(commerceErrorMessage(httpErr(413, "PAYLOAD_TOO_LARGE"), "merchantProfileImage")).toBe("Ảnh quá lớn. Chọn ảnh tối đa 5 MB.")
    expect(commerceErrorMessage(httpErr(409, "RESTAURANT_LOCKED"), "merchantProfileImage")).toBe("Hồ sơ đang chờ duyệt nên chưa sửa được.")
  })

  it("mất mạng, hết giờ chờ như merchantOrder; 5xx là câu chung; lỗi theo ô lấy câu của máy chủ", () => {
    for (const kind of ["network", "timeout"] as const) {
      const error = new ApiError({ kind, message: messageFor({ kind }) })
      expect(commerceErrorMessage(error, "merchantProfile")).toBe(commerceErrorMessage(error, "merchantOrder"))
    }
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), "merchantProfile")).toBe("Hệ thống đang bận, vui lòng thử lại sau")
    expect(commerceErrorMessage(httpErr(400, "VALIDATION_ERROR", { file: "Câu của ô" }), "merchantProfile")).toBe("Câu của ô")
  })

  it("mã mới là mã đã biết: ngữ cảnh khác không báo 'ngoài dự kiến'", () => {
    const codes = ["RESTAURANT_LOCKED", "RESTAURANT_ALREADY_EXISTS", "DOCUMENT_LOCKED", "DOCUMENTS_REJECTED", "DOCUMENT_NOT_FOUND"]
    for (const code of codes) {
      expect(commerceErrorMessage(httpErr(409, code), "flashSale")).not.toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
    }
  })
})
