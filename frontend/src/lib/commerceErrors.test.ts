import { describe, expect, it } from "vitest"
import { z } from "zod"
import {
  commerceErrorMessage,
  isRetryableOrderError,
  readDetails,
  type CommerceContext,
} from "@/lib/commerceErrors"
import { ApiError, messageFor } from "@/lib/errors"
import { currentRestaurantSchema } from "@/features/cart/api/types"

// Bảng câu: specs/009-giao-dien-dat-hang-cod/contracts/error-messages.md. Test theo mã và ngữ cảnh.

function httpErr(status: number, code: string | undefined, extra: Partial<ConstructorParameters<typeof ApiError>[0]> = {}) {
  return new ApiError({ kind: "http", status, code, message: messageFor({ kind: "http", status, code }), ...extra })
}

const network = new ApiError({ kind: "network", message: messageFor({ kind: "network" }) })
const timeout = new ApiError({ kind: "timeout", message: messageFor({ kind: "timeout" }) })

describe("commerceErrorMessage – duyệt quán (browse)", () => {
  it("404 RESTAURANT_NOT_FOUND", () => {
    expect(commerceErrorMessage(httpErr(404, "RESTAURANT_NOT_FOUND"), "browse")).toBe(
      "Không tìm thấy quán. Quán có thể đã ngừng hoạt động."
    )
  })

  it("400 VALIDATION_ERROR: dùng lỗi theo trường của server", () => {
    const err = httpErr(400, "VALIDATION_ERROR", { fieldErrors: { q: "Từ khóa phải có 2–150 ký tự" } })
    expect(commerceErrorMessage(err, "browse")).toBe("Từ khóa phải có 2–150 ký tự")
  })

  it("429 TOO_MANY_REQUESTS: đúng câu của messageFor (không sửa errors.ts)", () => {
    expect(commerceErrorMessage(httpErr(429, "TOO_MANY_REQUESTS"), "browse")).toBe(
      "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"
    )
  })

  it("404 ORDER_NOT_FOUND khi xem đơn", () => {
    expect(commerceErrorMessage(httpErr(404, "ORDER_NOT_FOUND"), "browse")).toBe("Không tìm thấy đơn")
  })

  it("mạng, hết giờ, 5xx: câu của messageFor", () => {
    expect(commerceErrorMessage(network, "browse")).toBe(messageFor({ kind: "network" }))
    expect(commerceErrorMessage(timeout, "browse")).toBe(messageFor({ kind: "timeout" }))
    expect(commerceErrorMessage(httpErr(502, undefined), "browse")).toBe("Hệ thống đang bận, vui lòng thử lại sau")
  })
})

describe("commerceErrorMessage – thêm món (addToCart)", () => {
  it.each([
    ["DISH_UNAVAILABLE", 409, "Món này vừa hết, bạn chọn món khác nhé"],
    ["DISH_NOT_FOUND", 404, "Món này không còn bán"],
    ["RESTAURANT_NOT_ACCEPTING_ORDERS", 409, "Quán đang tạm nghỉ, chưa nhận đơn"],
    ["CART_FULL", 409, "Giỏ đã đủ 30 món khác nhau. Xóa bớt món trong giỏ rồi thêm lại"],
    ["CART_QUANTITY_EXCEEDED", 409, "Mỗi món chỉ đặt tối đa 99 phần"],
    ["CART_STORE_UNAVAILABLE", 503, "Giỏ hàng tạm thời không dùng được, thử lại sau ít phút"],
    ["RESTAURANT_SERVICE_UNAVAILABLE", 503, "Chưa kiểm tra được món, thử lại sau ít phút"],
  ] as const)("%s", (code, status, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "addToCart")).toBe(expected)
  })

  it("409 CART_RESTAURANT_CONFLICT nêu tên quán trong details", () => {
    const err = httpErr(409, "CART_RESTAURANT_CONFLICT", {
      details: { currentRestaurant: { id: 144, name: "Cơm Niêu Hương Sen" } },
    })
    expect(commerceErrorMessage(err, "addToCart")).toBe(
      "Giỏ hàng đang có món của Cơm Niêu Hương Sen. Xóa giỏ cũ để thêm món của quán này?"
    )
  })

  it("409 CART_RESTAURANT_CONFLICT với details hỏng vẫn ra câu", () => {
    const err = httpErr(409, "CART_RESTAURANT_CONFLICT", { details: { currentRestaurant: "x" } })
    expect(commerceErrorMessage(err, "addToCart")).toBe(
      "Giỏ hàng đang có món của quán khác. Xóa giỏ cũ để thêm món của quán này?"
    )
  })

  it("400 VALIDATION_ERROR tại note", () => {
    const err = httpErr(400, "VALIDATION_ERROR", { fieldErrors: { note: "Ghi chú tối đa 200 ký tự" } })
    expect(commerceErrorMessage(err, "addToCart")).toBe("Ghi chú tối đa 200 ký tự")
  })
})

describe("commerceErrorMessage – sửa giỏ (editCart)", () => {
  it("404 CART_LINE_NOT_FOUND", () => {
    expect(commerceErrorMessage(httpErr(404, "CART_LINE_NOT_FOUND"), "editCart")).toBe("Món này không còn trong giỏ")
  })

  it("409 CART_QUANTITY_EXCEEDED khác câu của lúc thêm món", () => {
    expect(commerceErrorMessage(httpErr(409, "CART_QUANTITY_EXCEEDED"), "editCart")).toBe(
      "Gộp với dòng cùng ghi chú sẽ vượt 99 phần"
    )
  })

  it("503 CART_STORE_UNAVAILABLE", () => {
    expect(commerceErrorMessage(httpErr(503, "CART_STORE_UNAVAILABLE"), "editCart")).toBe(
      "Giỏ hàng tạm thời không dùng được, thử lại sau ít phút"
    )
  })
})

describe("commerceErrorMessage – đặt hàng (placeOrder)", () => {
  it.each([
    ["PRICE_CHANGED", 409, "Giá món hoặc phí giao vừa thay đổi. Kiểm tra lại rồi bấm Đặt hàng."],
    ["DISH_UNAVAILABLE", 409, "Có món không còn bán. Các món này đã được bỏ khỏi giỏ."],
    ["RESTAURANT_NOT_ACCEPTING_ORDERS", 409, "Quán đang tạm nghỉ, chưa đặt được"],
    ["CART_EMPTY", 409, "Giỏ hàng trống hoặc đã hết hạn"],
    ["ORDER_REQUEST_IN_PROGRESS", 409, "Đơn đang được xử lý, bấm Thử lại sau vài giây"],
    ["IDEMPOTENCY_KEY_REUSED", 409, "Đơn này khác với lần gửi trước. Kiểm tra lại thông tin rồi bấm Đặt hàng."],
    ["RESTAURANT_SERVICE_UNAVAILABLE", 503, "Chưa kiểm tra được quán và món, thử lại sau ít phút"],
    ["CART_STORE_UNAVAILABLE", 503, "Giỏ hàng tạm thời không dùng được, thử lại sau ít phút"],
    ["ORDER_CODE_EXHAUSTED", 503, "Hệ thống tạm ngưng nhận đơn trong hôm nay, thử lại sau"],
    ["PAYMENT_METHOD_NOT_SUPPORTED", 400, "Có lỗi ngoài dự kiến, vui lòng thử lại"],
    ["INTERNAL_ERROR", 500, "Có lỗi ngoài dự kiến, vui lòng thử lại"],
  ] as const)("%s", (code, status, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "placeOrder")).toBe(expected)
  })

  it("mạng và hết giờ có lời dặn bấm Thử lại", () => {
    expect(commerceErrorMessage(network, "placeOrder")).toBe(
      "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm Thử lại"
    )
    expect(commerceErrorMessage(timeout, "placeOrder")).toBe(
      "Hệ thống phản hồi quá chậm. Bấm Thử lại để gửi lại đúng đơn này"
    )
  })

  it("mã lạ khi đặt hàng: câu ngoài dự kiến", () => {
    expect(commerceErrorMessage(httpErr(409, "SOMETHING_NEW"), "placeOrder")).toBe(
      "Có lỗi ngoài dự kiến, vui lòng thử lại"
    )
  })
})

describe("commerceErrorMessage – hủy đơn (cancelOrder)", () => {
  it("409 INVALID_STATUS_TRANSITION dùng serverMessage", () => {
    const err = httpErr(409, "INVALID_STATUS_TRANSITION", { serverMessage: "Không thể hủy: quán đã xác nhận đơn" })
    expect(commerceErrorMessage(err, "cancelOrder")).toBe("Không thể hủy: quán đã xác nhận đơn")
  })

  it("409 INVALID_STATUS_TRANSITION thiếu serverMessage", () => {
    expect(commerceErrorMessage(httpErr(409, "INVALID_STATUS_TRANSITION"), "cancelOrder")).toBe(
      "Đơn đã đổi trạng thái, không hủy được"
    )
  })

  it("404 ORDER_NOT_FOUND", () => {
    expect(commerceErrorMessage(httpErr(404, "ORDER_NOT_FOUND"), "cancelOrder")).toBe("Không tìm thấy đơn")
  })

  it("400 VALIDATION_ERROR tại reason", () => {
    const err = httpErr(400, "VALIDATION_ERROR", { fieldErrors: { reason: "Lý do tối đa 255 ký tự" } })
    expect(commerceErrorMessage(err, "cancelOrder")).toBe("Lý do tối đa 255 ký tự")
  })

  it("mạng: câu của messageFor", () => {
    expect(commerceErrorMessage(network, "cancelOrder")).toBe(messageFor({ kind: "network" }))
  })
})

describe("commerceErrorMessage – mã chung", () => {
  it("403 FORBIDDEN", () => {
    expect(commerceErrorMessage(httpErr(403, "FORBIDDEN"), "browse")).toBe(
      "Bạn không có quyền thực hiện thao tác này"
    )
  })

  it("401 UNAUTHENTICATED: câu phiên hết hạn của messageFor", () => {
    expect(commerceErrorMessage(httpErr(401, "UNAUTHENTICATED"), "editCart")).toBe(
      messageFor({ kind: "http", status: 401, code: "UNAUTHENTICATED" })
    )
  })

  it("không bao giờ trả chuỗi rỗng ở mọi ngữ cảnh", () => {
    const contexts: CommerceContext[] = ["browse", "addToCart", "editCart", "placeOrder", "cancelOrder"]
    const codes = [
      undefined,
      "VALIDATION_ERROR",
      "PAYMENT_METHOD_NOT_SUPPORTED",
      "UNAUTHENTICATED",
      "FORBIDDEN",
      "ORDER_NOT_FOUND",
      "DISH_NOT_FOUND",
      "CART_LINE_NOT_FOUND",
      "NOT_FOUND",
      "CART_RESTAURANT_CONFLICT",
      "CART_FULL",
      "CART_QUANTITY_EXCEEDED",
      "DISH_UNAVAILABLE",
      "RESTAURANT_NOT_ACCEPTING_ORDERS",
      "CART_EMPTY",
      "PRICE_CHANGED",
      "ORDER_REQUEST_IN_PROGRESS",
      "IDEMPOTENCY_KEY_REUSED",
      "INVALID_STATUS_TRANSITION",
      "RESTAURANT_SERVICE_UNAVAILABLE",
      "CART_STORE_UNAVAILABLE",
      "ORDER_CODE_EXHAUSTED",
      "INTERNAL_ERROR",
      "RESTAURANT_NOT_FOUND",
      "TOO_MANY_REQUESTS",
      "SOMETHING_NEW",
    ]
    for (const context of contexts) {
      for (const code of codes) {
        for (const status of [400, 404, 409, 429, 500, 503]) {
          expect(commerceErrorMessage(httpErr(status, code), context).trim().length).toBeGreaterThan(0)
        }
      }
      expect(commerceErrorMessage(network, context).trim().length).toBeGreaterThan(0)
      expect(commerceErrorMessage(timeout, context).trim().length).toBeGreaterThan(0)
    }
  })
})

describe("readDetails: kiểm details bằng zod", () => {
  const schema = z.object({ currentRestaurant: currentRestaurantSchema })

  it("đúng hình dạng → trả dữ liệu đã kiểm", () => {
    const err = httpErr(409, "CART_RESTAURANT_CONFLICT", { details: { currentRestaurant: { id: 1, name: "A" } } })
    expect(readDetails(err, schema)).toEqual({ currentRestaurant: { id: 1, name: "A" } })
  })

  it("sai hình dạng hoặc thiếu → undefined", () => {
    expect(readDetails(httpErr(409, "X", { details: { currentRestaurant: { id: "1" } } }), schema)).toBeUndefined()
    expect(readDetails(httpErr(409, "X"), schema)).toBeUndefined()
    expect(readDetails(network, schema)).toBeUndefined()
  })
})

describe("isRetryableOrderError (D105)", () => {
  it("mạng, hết giờ, 503, ORDER_REQUEST_IN_PROGRESS → thử lại được", () => {
    expect(isRetryableOrderError(network)).toBe(true)
    expect(isRetryableOrderError(timeout)).toBe(true)
    expect(isRetryableOrderError(httpErr(503, "CART_STORE_UNAVAILABLE"))).toBe(true)
    expect(isRetryableOrderError(httpErr(503, undefined))).toBe(true)
    expect(isRetryableOrderError(httpErr(409, "ORDER_REQUEST_IN_PROGRESS"))).toBe(true)
  })

  it("lỗi khác → không", () => {
    for (const [status, code] of [
      [409, "PRICE_CHANGED"],
      [409, "DISH_UNAVAILABLE"],
      [409, "RESTAURANT_NOT_ACCEPTING_ORDERS"],
      [409, "CART_EMPTY"],
      [409, "IDEMPOTENCY_KEY_REUSED"],
      [400, "VALIDATION_ERROR"],
      [500, "INTERNAL_ERROR"],
      [409, "SOMETHING_NEW"],
    ] as const) {
      expect(isRetryableOrderError(httpErr(status, code))).toBe(false)
    }
  })
})

// ---- 012: thanh toán VNPay. Bảng câu: specs/012-giao-dien-thanh-toan/contracts/error-messages-delta.md mục 1–3.

const PAYMENT_CODES = [
  "PAYMENT_NOT_FOUND",
  "PAYMENT_NOT_ONLINE",
  "PAYMENT_NOT_PENDING",
  "PAYMENT_EXPIRED",
  "PAYMENT_NOT_CONFIGURED",
] as const

describe("commerceErrorMessage – lấy liên kết thanh toán (payment)", () => {
  it("năm mã PAYMENT_*: mỗi mã một câu riêng, khác nhau và khác câu chung", () => {
    const status: Record<(typeof PAYMENT_CODES)[number], number> = {
      PAYMENT_NOT_FOUND: 404,
      PAYMENT_NOT_ONLINE: 409,
      PAYMENT_NOT_PENDING: 409,
      PAYMENT_EXPIRED: 409,
      PAYMENT_NOT_CONFIGURED: 503,
    }
    const messages = PAYMENT_CODES.map((code) => commerceErrorMessage(httpErr(status[code], code), "payment"))
    expect(new Set(messages).size).toBe(5)
    const generic = messageFor({ kind: "http", status: 409, code: "X" })
    for (const m of messages) expect(m).not.toBe(generic)
  })

  it("câu đúng theo contract", () => {
    expect(commerceErrorMessage(httpErr(404, "PAYMENT_NOT_FOUND"), "payment")).toBe(
      "Không tìm thấy thanh toán của đơn này."
    )
    expect(commerceErrorMessage(httpErr(409, "PAYMENT_NOT_ONLINE"), "payment")).toBe(
      "Đơn này thanh toán khi nhận hàng, không cần thanh toán trực tuyến."
    )
    expect(commerceErrorMessage(httpErr(409, "PAYMENT_NOT_PENDING", { details: { currentStatus: "PAID" } }), "payment")).toBe(
      "Đơn này không còn chờ thanh toán (đơn đã được thanh toán hoặc đã hủy)."
    )
    expect(commerceErrorMessage(httpErr(409, "PAYMENT_EXPIRED"), "payment")).toBe(
      "Đã quá hạn thanh toán của đơn này. Đơn sẽ tự hủy."
    )
    expect(commerceErrorMessage(httpErr(503, "PAYMENT_NOT_CONFIGURED"), "payment")).toBe(
      "Cổng thanh toán đang bảo trì, vui lòng thử lại sau ít phút."
    )
  })

  it("mạng và hết giờ: câu có nút Thử lại; 429: câu của messageFor", () => {
    expect(commerceErrorMessage(network, "payment")).toBe(
      "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm Thử lại"
    )
    expect(commerceErrorMessage(timeout, "payment")).toBe("Hệ thống phản hồi quá chậm. Bấm Thử lại")
    expect(commerceErrorMessage(httpErr(429, "TOO_MANY_REQUESTS"), "payment")).toBe(
      messageFor({ kind: "http", status: 429, code: "TOO_MANY_REQUESTS" })
    )
  })

  it("5xx và mã lạ: câu ngoài dự kiến", () => {
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), "payment")).toBe(
      "Có lỗi ngoài dự kiến, vui lòng thử lại"
    )
    expect(commerceErrorMessage(httpErr(502, undefined), "payment")).toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
    expect(commerceErrorMessage(httpErr(409, "SOMETHING_NEW"), "payment")).toBe(
      "Có lỗi ngoài dự kiến, vui lòng thử lại"
    )
  })

  it("401 và 403: câu chung", () => {
    expect(commerceErrorMessage(httpErr(401, "UNAUTHENTICATED"), "payment")).toBe(
      messageFor({ kind: "http", status: 401, code: "UNAUTHENTICATED" })
    )
    expect(commerceErrorMessage(httpErr(403, "FORBIDDEN"), "payment")).toBe("Bạn không có quyền thực hiện thao tác này")
  })
})

describe("commerceErrorMessage – trạng thái thanh toán (paymentStatus)", () => {
  it("404 PAYMENT_NOT_FOUND và 403 FORBIDDEN có câu riêng", () => {
    expect(commerceErrorMessage(httpErr(404, "PAYMENT_NOT_FOUND"), "paymentStatus")).toBe(
      "Không tìm thấy thanh toán của đơn này."
    )
    expect(commerceErrorMessage(httpErr(403, "FORBIDDEN"), "paymentStatus")).toBe(
      "Bạn không có quyền xem thanh toán này."
    )
  })

  it("mạng, hết giờ, 429, 5xx rơi về messageFor", () => {
    expect(commerceErrorMessage(network, "paymentStatus")).toBe(messageFor({ kind: "network" }))
    expect(commerceErrorMessage(timeout, "paymentStatus")).toBe(messageFor({ kind: "timeout" }))
    expect(commerceErrorMessage(httpErr(429, "TOO_MANY_REQUESTS"), "paymentStatus")).toBe(
      "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"
    )
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), "paymentStatus")).toBe(
      messageFor({ kind: "http", status: 500, code: "INTERNAL_ERROR" })
    )
    expect(commerceErrorMessage(httpErr(503, undefined), "paymentStatus")).toBe(
      messageFor({ kind: "http", status: 503 })
    )
  })

  it("mã lạ không trả chuỗi rỗng", () => {
    expect(commerceErrorMessage(httpErr(418, "SOMETHING_NEW"), "paymentStatus").trim().length).toBeGreaterThan(0)
  })
})

describe("commerceErrorMessage – đường Mock (mockPayment)", () => {
  it("404 NOT_FOUND: câu cổng thử nghiệm không bật", () => {
    expect(commerceErrorMessage(httpErr(404, "NOT_FOUND"), "mockPayment")).toBe(
      "Cổng thanh toán thử nghiệm không bật. Hệ thống đang dùng cổng thanh toán thật."
    )
  })

  it("các mã PAYMENT_* có câu riêng của trang Mock", () => {
    expect(commerceErrorMessage(httpErr(404, "PAYMENT_NOT_FOUND"), "mockPayment")).toBe(
      "Không tìm thấy thanh toán của đơn này."
    )
    expect(commerceErrorMessage(httpErr(409, "PAYMENT_NOT_PENDING"), "mockPayment")).toBe(
      "Giao dịch này đã được xử lý hoặc không còn chờ thanh toán."
    )
    expect(commerceErrorMessage(httpErr(409, "PAYMENT_EXPIRED"), "mockPayment")).toBe(
      "Giao dịch đã quá hạn thanh toán."
    )
    expect(commerceErrorMessage(httpErr(409, "PAYMENT_NOT_ONLINE"), "mockPayment")).toBe(
      "Đơn này thanh toán khi nhận hàng."
    )
    expect(commerceErrorMessage(httpErr(503, "PAYMENT_NOT_CONFIGURED"), "mockPayment")).toBe(
      "Cổng thanh toán thử nghiệm chưa được cấu hình."
    )
  })

  it("400 VALIDATION_ERROR, 500, mạng, hết giờ rơi về messageFor", () => {
    expect(commerceErrorMessage(httpErr(400, "VALIDATION_ERROR"), "mockPayment")).toBe(
      messageFor({ kind: "http", status: 400, code: "VALIDATION_ERROR" })
    )
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), "mockPayment")).toBe(
      messageFor({ kind: "http", status: 500, code: "INTERNAL_ERROR" })
    )
    expect(commerceErrorMessage(network, "mockPayment")).toBe(messageFor({ kind: "network" }))
    expect(commerceErrorMessage(timeout, "mockPayment")).toBe(messageFor({ kind: "timeout" }))
  })

  it("NOT_FOUND ở ngữ cảnh khác không ra câu của cổng thử nghiệm", () => {
    expect(commerceErrorMessage(httpErr(404, "NOT_FOUND"), "payment")).not.toContain("thử nghiệm")
    expect(commerceErrorMessage(httpErr(404, "NOT_FOUND"), "paymentStatus")).not.toContain("thử nghiệm")
  })
})

describe("commerceErrorMessage – thanh toán: không câu nào hứa đặt lại (SC-006)", () => {
  it("không chứa 'giỏ hàng', 'đặt lại', 'mua lại' ở ba ngữ cảnh, mọi mã, mọi trạng thái", () => {
    const contexts = ["payment", "paymentStatus", "mockPayment"] as const
    const codes = [undefined, ...PAYMENT_CODES, "NOT_FOUND", "VALIDATION_ERROR", "FORBIDDEN", "TOO_MANY_REQUESTS", "INTERNAL_ERROR", "SOMETHING_NEW"]
    const banned = [/giỏ hàng/i, /đặt lại/i, /mua lại/i]
    for (const context of contexts) {
      const all: string[] = [commerceErrorMessage(network, context), commerceErrorMessage(timeout, context)]
      for (const code of codes) {
        for (const status of [400, 403, 404, 409, 429, 500, 503]) {
          all.push(commerceErrorMessage(httpErr(status, code), context))
        }
      }
      for (const m of all) {
        expect(m.trim().length).toBeGreaterThan(0)
        for (const re of banned) expect(m).not.toMatch(re)
      }
    }
  })
})

// 016: mua Flash Sale (specs/014-fs-giu-suat/contracts/purchase-api.md mục 4).
describe("commerceErrorMessage – mua Flash Sale (flashSale)", () => {
  it.each([
    ["ITEM_NOT_FOUND", 404, "Không tìm thấy món Flash Sale này."],
    ["SESSION_NOT_STARTED", 409, "Phiên chưa mở. Chờ tới giờ mở rồi bấm lại."],
    ["SESSION_ENDED", 409, "Phiên đã kết thúc."],
    ["ITEM_WITHDRAWN", 409, "Món này đã ngừng bán trong phiên."],
    ["LIMIT_EXCEEDED", 409, "Số lượng vượt mức tối đa cho mỗi khách. Giảm số lượng rồi thử lại."],
    ["ALREADY_RESERVED", 409, "Bạn đã giữ suất món này rồi."],
    ["SOLD_OUT", 409, "Không còn đủ suất."],
    ["PURCHASE_BUSY", 503, "Đang có nhiều người mua cùng lúc. Thử lại sau vài giây."],
    ["RESERVATION_UNAVAILABLE", 503, "Chưa giữ được suất. Bấm lại để thử lần nữa."],
    ["SERVICE_UNAVAILABLE", 503, "Hệ thống đang bận. Thử lại sau vài giây."],
    ["TOO_MANY_REQUESTS", 429, "Bạn bấm hơi nhanh. Chờ vài giây rồi thử lại."],
    [undefined, 429, "Bạn bấm hơi nhanh. Chờ vài giây rồi thử lại."],
  ] as const)("%s (%s)", (code, status, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "flashSale")).toBe(expected)
  })

  it("mất mạng, hết giờ chờ", () => {
    expect(commerceErrorMessage(network, "flashSale")).toBe("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
    expect(commerceErrorMessage(timeout, "flashSale")).toBe("Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả.")
  })

  it("503 không có mã: vẫn câu ngoài dự kiến", () => {
    expect(commerceErrorMessage(httpErr(503, undefined), "flashSale")).toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
  })

  it("500 và mã lạ: câu ngoài dự kiến; hết phiên đăng nhập giữ câu chung", () => {
    const unexpected = "Có lỗi ngoài dự kiến, vui lòng thử lại"
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), "flashSale")).toBe(unexpected)
    expect(commerceErrorMessage(httpErr(409, "MA_LA"), "flashSale")).toBe(unexpected)
    expect(commerceErrorMessage(httpErr(401, "UNAUTHENTICATED"), "flashSale")).toBe(
      messageFor({ kind: "http", status: 401, code: "UNAUTHENTICATED" })
    )
  })
})

// 017: chủ quán xử lý đơn (specs/008-order-service/contracts/merchant-order-api.md) và nhận đơn (004 mục 8).
describe("commerceErrorMessage – chủ quán xử lý đơn (merchantOrder)", () => {
  const conflict = (details?: Record<string, unknown>) => httpErr(409, "INVALID_STATUS_TRANSITION", { details, serverMessage: "câu máy chủ" })

  it.each([
    [{ currentStatus: "CANCELLED" }, "Đơn này đã bị hủy nên không thao tác được nữa."],
    [{ currentStatus: "CONFIRMED" }, 'Đơn đã ở trạng thái "Quán đã xác nhận".'],
    [{ currentStatus: "COMPLETED" }, 'Đơn đã ở trạng thái "Hoàn tất".'],
    [{ currentStatus: "LA_GI" }, "Đơn vừa đổi trạng thái."],
    [{}, "Đơn vừa đổi trạng thái."],
    [undefined, "Đơn vừa đổi trạng thái."],
  ])("INVALID_STATUS_TRANSITION %o", (details, expected) => {
    expect(commerceErrorMessage(conflict(details), "merchantOrder")).toBe(expected)
  })

  it("ORDER_NOT_FOUND và FORBIDDEN cùng một câu", () => {
    const expected = "Không tìm thấy đơn này trong quán của bạn."
    expect(commerceErrorMessage(httpErr(404, "ORDER_NOT_FOUND"), "merchantOrder")).toBe(expected)
    expect(commerceErrorMessage(httpErr(403, "FORBIDDEN"), "merchantOrder")).toBe(expected)
  })

  it("VALIDATION_ERROR: câu của trường reason", () => {
    const err = httpErr(400, "VALIDATION_ERROR", { fieldErrors: { khac: "Câu khác", reason: "Lý do từ 1 đến 255 ký tự" } })
    expect(commerceErrorMessage(err, "merchantOrder")).toBe("Lý do từ 1 đến 255 ký tự")
  })
})

describe("commerceErrorMessage – trạng thái nhận đơn (merchantRestaurant)", () => {
  it("quán chưa duyệt, chưa có hồ sơ", () => {
    expect(commerceErrorMessage(httpErr(409, "RESTAURANT_STATE_INVALID"), "merchantRestaurant")).toBe("Quán được duyệt rồi mới nhận đơn được.")
    expect(commerceErrorMessage(httpErr(404, "RESTAURANT_NOT_FOUND"), "merchantRestaurant")).toBe("Bạn chưa khai hồ sơ quán.")
  })

  it("mất mạng, hết giờ chờ: cùng câu ở hai ngữ cảnh chủ quán; 5xx là câu chung", () => {
    for (const context of ["merchantOrder", "merchantRestaurant"] as const) {
      expect(commerceErrorMessage(network, context)).toBe("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
      expect(commerceErrorMessage(timeout, context)).toBe("Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả.")
      expect(commerceErrorMessage(httpErr(503, undefined), context)).toBe("Hệ thống đang bận, vui lòng thử lại sau")
    }
  })
})

// 017 lượt 2: chủ quán đăng ký món Flash Sale (specs/013-fs-phien/contracts/merchant-api.md).
describe("commerceErrorMessage – đăng ký món Flash Sale (merchantFlashSale)", () => {
  it.each([
    [404, "SESSION_NOT_FOUND", "Phiên này không còn nhận đăng ký."],
    [409, "SESSION_NOT_SCHEDULED", "Phiên này không còn nhận đăng ký."],
    [409, "ITEM_ALREADY_REGISTERED", "Món này đã được đăng ký trong phiên."],
    [404, "DISH_NOT_FOUND", "Không đăng ký được món này. Món có thể vừa bị gỡ hoặc đang chờ duyệt lại."],
    [503, "RESTAURANT_SERVICE_UNAVAILABLE", "Chưa kiểm tra được món. Thử lại sau ít phút."],
  ])("%i %s", (status, code, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), "merchantFlashSale")).toBe(expected)
  })

  it("mất mạng, hết giờ chờ như merchantOrder; 5xx là câu chung", () => {
    for (const error of [network, timeout]) {
      expect(commerceErrorMessage(error, "merchantFlashSale")).toBe(commerceErrorMessage(error, "merchantOrder"))
    }
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), "merchantFlashSale")).toBe("Hệ thống đang bận, vui lòng thử lại sau")
  })

  it("mã mới là mã đã biết: ngữ cảnh khác không báo 'ngoài dự kiến'", () => {
    for (const code of ["SESSION_NOT_FOUND", "SESSION_NOT_SCHEDULED", "ITEM_ALREADY_REGISTERED"]) {
      expect(commerceErrorMessage(httpErr(409, code), "flashSale")).not.toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
    }
  })
})

// 017 lượt 3: món ăn và danh mục của quán (specs/005-thuc-don/contracts/menu-api.md).
describe("commerceErrorMessage – món và danh mục của quán", () => {
  it.each([
    ["merchantDish", 409, "STALE_VERSION", "Món vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."],
    ["merchantDish", 409, "DISH_LOCKED", "Món đang chờ duyệt nên chưa sửa được."],
    ["merchantDish", 409, "DISH_REMOVED", "Món đã bị gỡ nên không sửa được. Hãy tạo món mới."],
    ["merchantDish", 404, "DISH_NOT_FOUND", "Không tìm thấy món này. Món có thể đã bị xóa."],
    ["merchantDish", 413, "PAYLOAD_TOO_LARGE", "Ảnh quá lớn. Chọn ảnh tối đa 5 MB."],
    ["merchantCategory", 409, "CATEGORY_NAME_TAKEN", "Đã có danh mục tên này."],
    ["merchantCategory", 404, "CATEGORY_NOT_FOUND", "Danh mục này không còn nữa."],
    ["merchantCategory", 409, "CATEGORY_LIST_CHANGED", "Danh mục vừa thay đổi ở nơi khác. Đã tải lại, hãy sắp xếp lại."],
  ] as const)("%s %i %s", (context, status, code, expected) => {
    expect(commerceErrorMessage(httpErr(status, code), context)).toBe(expected)
  })

  it.each(["merchantDish", "merchantCategory"] as const)("%s: mất mạng, hết giờ chờ như merchantOrder; 5xx là câu chung", (context) => {
    for (const error of [network, timeout]) {
      expect(commerceErrorMessage(error, context)).toBe(commerceErrorMessage(error, "merchantOrder"))
    }
    expect(commerceErrorMessage(httpErr(500, "INTERNAL_ERROR"), context)).toBe("Hệ thống đang bận, vui lòng thử lại sau")
  })

  it.each([
    ["merchantDish", "categoryId"],
    ["merchantCategory", "name"],
  ] as const)("%s: lỗi theo ô lấy câu của máy chủ", (context, field) => {
    const error = new ApiError({ kind: "http", message: "x", status: 400, code: "VALIDATION_ERROR", fieldErrors: { [field]: "Câu của ô" } })
    expect(commerceErrorMessage(error, context)).toBe("Câu của ô")
  })

  it("mã mới là mã đã biết: ngữ cảnh khác không báo 'ngoài dự kiến'", () => {
    const codes = ["STALE_VERSION", "DISH_LOCKED", "DISH_REMOVED", "PAYLOAD_TOO_LARGE", "CATEGORY_NAME_TAKEN", "CATEGORY_NOT_FOUND", "CATEGORY_LIST_CHANGED"]
    for (const code of codes) {
      expect(commerceErrorMessage(httpErr(409, code), "flashSale")).not.toBe("Có lỗi ngoài dự kiến, vui lòng thử lại")
    }
  })
})
