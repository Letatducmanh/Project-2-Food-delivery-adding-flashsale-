import { z } from "zod"
import { currentRestaurantSchema } from "@/features/cart/api/types"
import { messageFor, type ApiError } from "@/lib/errors"

/**
 * Ánh xạ mã lỗi của 006, 008 sang câu tiếng Việt theo ngữ cảnh (specs/009-giao-dien-dat-hang-cod/research.md D104,
 * contracts/error-messages.md). Hàm thuần; mã lạ rơi về `messageFor` của 003. Không bao giờ trả chuỗi rỗng.
 * Sửa chữ thì sửa ở mô-đun này.
 */
export type CommerceContext = "browse" | "addToCart" | "editCart" | "placeOrder" | "cancelOrder"

const UNEXPECTED = "Có lỗi ngoài dự kiến, vui lòng thử lại"
const CART_STORE_DOWN = "Giỏ hàng tạm thời không dùng được, thử lại sau ít phút"

/** Mã lỗi đã biết của 008 (common.md mục 3) và 006; dùng để nhận ra "mã lạ" khi đặt hàng. */
const KNOWN_CODES = new Set([
  "VALIDATION_ERROR",
  "UNAUTHENTICATED",
  "FORBIDDEN",
  "TOO_MANY_REQUESTS",
  "ORDER_NOT_FOUND",
  "RESTAURANT_NOT_FOUND",
  "DISH_NOT_FOUND",
  "CART_LINE_NOT_FOUND",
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
])

/** Kiểm `error.details` bằng zod; sai hình dạng hoặc không có → `undefined` (data-model.md mục 6). */
export function readDetails<T>(error: ApiError, schema: z.ZodType<T>): T | undefined {
  if (error.details === undefined) return undefined
  const parsed = schema.safeParse(error.details)
  return parsed.success ? parsed.data : undefined
}

/** Lỗi đặt hàng thử lại được với cùng `Idempotency-Key` (D105): mạng, hết giờ, 503, yêu cầu đang xử lý. */
export function isRetryableOrderError(error: ApiError): boolean {
  return (
    error.kind === "network" ||
    error.kind === "timeout" ||
    error.status === 503 ||
    error.code === "ORDER_REQUEST_IN_PROGRESS"
  )
}

/** Lỗi theo trường của server: ưu tiên `preferField`, rồi trường đầu tiên; không có → `undefined`. */
function fieldMessage(error: ApiError, preferField?: string): string | undefined {
  if (preferField && error.fieldErrors[preferField]) return error.fieldErrors[preferField]
  return Object.values(error.fieldErrors)[0]
}

function fallback(error: ApiError): string {
  return messageFor({
    kind: error.kind,
    status: error.status,
    code: error.code,
    serverMessage: error.serverMessage,
    fieldErrors: error.fieldErrors,
  })
}

/** Hình dạng `details` của `CART_RESTAURANT_CONFLICT`. */
export const conflictDetailsSchema = z.object({ currentRestaurant: currentRestaurantSchema })

function conflictMessage(error: ApiError): string {
  const name = readDetails(error, conflictDetailsSchema)?.currentRestaurant.name
  return `Giỏ hàng đang có món của ${name ?? "quán khác"}. Xóa giỏ cũ để thêm món của quán này?`
}

function cartMessage(error: ApiError, context: "addToCart" | "editCart"): string | undefined {
  switch (error.code) {
    case "CART_RESTAURANT_CONFLICT":
      return conflictMessage(error)
    case "DISH_UNAVAILABLE":
      return "Món này vừa hết, bạn chọn món khác nhé"
    case "DISH_NOT_FOUND":
      return "Món này không còn bán"
    case "RESTAURANT_NOT_ACCEPTING_ORDERS":
      return "Quán đang tạm nghỉ, chưa nhận đơn"
    case "CART_FULL":
      return "Giỏ đã đủ 30 món khác nhau. Xóa bớt món trong giỏ rồi thêm lại"
    case "CART_QUANTITY_EXCEEDED":
      return context === "addToCart" ? "Mỗi món chỉ đặt tối đa 99 phần" : "Gộp với dòng cùng ghi chú sẽ vượt 99 phần"
    case "CART_LINE_NOT_FOUND":
      return "Món này không còn trong giỏ"
    case "CART_STORE_UNAVAILABLE":
      return CART_STORE_DOWN
    case "RESTAURANT_SERVICE_UNAVAILABLE":
      return "Chưa kiểm tra được món, thử lại sau ít phút"
    case "VALIDATION_ERROR":
      return fieldMessage(error, context === "addToCart" ? "note" : undefined)
    default:
      return undefined
  }
}

function placeOrderMessage(error: ApiError): string | undefined {
  if (error.kind === "network") return "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm Thử lại"
  if (error.kind === "timeout") return "Hệ thống phản hồi quá chậm. Bấm Thử lại để gửi lại đúng đơn này"
  switch (error.code) {
    case "PRICE_CHANGED":
      return "Giá món hoặc phí giao vừa thay đổi. Kiểm tra lại rồi bấm Đặt hàng."
    case "DISH_UNAVAILABLE":
      return "Có món không còn bán. Các món này đã được bỏ khỏi giỏ."
    case "RESTAURANT_NOT_ACCEPTING_ORDERS":
      return "Quán đang tạm nghỉ, chưa đặt được"
    case "CART_EMPTY":
      return "Giỏ hàng trống hoặc đã hết hạn"
    case "IDEMPOTENCY_KEY_REUSED":
      return "Đơn này khác với lần gửi trước. Kiểm tra lại thông tin rồi bấm Đặt hàng."
    case "ORDER_REQUEST_IN_PROGRESS":
      return "Đơn đang được xử lý, bấm Thử lại sau vài giây"
    case "RESTAURANT_SERVICE_UNAVAILABLE":
      return "Chưa kiểm tra được quán và món, thử lại sau ít phút"
    case "CART_STORE_UNAVAILABLE":
      return CART_STORE_DOWN
    case "ORDER_CODE_EXHAUSTED":
      return "Hệ thống tạm ngưng nhận đơn trong hôm nay, thử lại sau"
    case "VALIDATION_ERROR":
      return undefined
    default:
      break
  }
  // `500`, `PAYMENT_METHOD_NOT_SUPPORTED` (không thể xảy ra vì giao diện chỉ gửi COD) và mã lạ: câu ngoài dự kiến.
  if (error.status === 500 || error.code === "PAYMENT_METHOD_NOT_SUPPORTED") return UNEXPECTED
  if (error.code !== undefined && !KNOWN_CODES.has(error.code)) return UNEXPECTED
  return undefined
}

function cancelOrderMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "INVALID_STATUS_TRANSITION":
      return error.serverMessage ?? "Đơn đã đổi trạng thái, không hủy được"
    case "VALIDATION_ERROR":
      return fieldMessage(error, "reason")
    default:
      return undefined
  }
}

function browseMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "RESTAURANT_NOT_FOUND":
      return "Không tìm thấy quán. Quán có thể đã ngừng hoạt động."
    case "VALIDATION_ERROR":
      return fieldMessage(error)
    default:
      return undefined
  }
}

/** Câu hiển thị cho lỗi `error` trong ngữ cảnh `context`. */
export function commerceErrorMessage(error: ApiError, context: CommerceContext): string {
  let message: string | undefined
  switch (context) {
    case "browse":
      message = browseMessage(error)
      break
    case "addToCart":
    case "editCart":
      message = cartMessage(error, context)
      break
    case "placeOrder":
      message = placeOrderMessage(error)
      break
    case "cancelOrder":
      message = cancelOrderMessage(error)
      break
  }
  if (message === undefined) {
    if (error.code === "ORDER_NOT_FOUND") message = "Không tìm thấy đơn"
    else if (error.code === "FORBIDDEN") message = "Bạn không có quyền thực hiện thao tác này"
  }
  const result = message?.trim() ? message : fallback(error)
  return result.trim() ? result : "Đã xảy ra lỗi, vui lòng thử lại"
}
