import { z } from "zod"
import { currentRestaurantSchema } from "@/features/cart/api/types"
import { sessionWindow } from "@/features/flash-sale/sessionView"
import { currentStatusSchema, type OrderStatus } from "@/features/orders/api/types"
import { messageFor, type ApiError } from "@/lib/errors"
import { getStatusInfo } from "@/lib/status"
import { DOCUMENT_UPLOAD, IMAGE_UPLOAD, type UploadRule } from "@/lib/uploadFile"

/**
 * Ánh xạ mã lỗi của 006, 008 sang câu tiếng Việt theo ngữ cảnh (specs/009-giao-dien-dat-hang-cod/research.md D104,
 * contracts/error-messages.md). Hàm thuần; mã lạ rơi về `messageFor` của 003. Không bao giờ trả chuỗi rỗng.
 * Sửa chữ thì sửa ở mô-đun này.
 */
export type CommerceContext =
  | "browse"
  | "addToCart"
  | "editCart"
  | "placeOrder"
  | "cancelOrder"
  // 012 (contracts/error-messages-delta.md): lấy liên kết thanh toán, đọc trạng thái thanh toán, đường Mock.
  | "payment"
  | "paymentStatus"
  | "mockPayment"
  // 016: giữ suất Flash Sale (specs/014-fs-giu-suat/contracts/purchase-api.md mục 4).
  | "flashSale"
  // 017: chủ quán xử lý đơn (008 merchant-order-api.md) và bật, tạm ngưng nhận đơn (004 mục 8).
  | "merchantOrder"
  | "merchantRestaurant"
  // 017: chủ quán đăng ký món Flash Sale (013 merchant-api.md).
  | "merchantFlashSale"
  // 017: món và danh mục của quán (005 menu-api.md).
  | "merchantDish"
  | "merchantCategory"
  // 017: hồ sơ quán (004 restaurant-api.md, 007 merchant-media-api.md); logo và ảnh bìa có giới hạn dung lượng riêng.
  | "merchantProfile"
  | "merchantProfileImage"
  // 018: quản trị viên duyệt nhà hàng (004 restaurant-api.md mục 9 đến 16).
  | "adminRestaurant"
  // 018: quản trị viên duyệt và gỡ món (005 admin-dish-api.md).
  | "adminDish"
  // 018: quản trị viên quản lý phiên Flash Sale và duyệt đăng ký (013 admin-api.md).
  | "adminFlashSale"
  // 018: quản trị viên chạy lại lệnh hoàn tiền (011 payment-api.md mục 7).
  | "adminRefund"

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
  // 012: payment-service (specs/011 contracts/payment-api.md)
  "PAYMENT_NOT_FOUND",
  "PAYMENT_NOT_ONLINE",
  "PAYMENT_NOT_PENDING",
  "PAYMENT_EXPIRED",
  "PAYMENT_NOT_CONFIGURED",
  // 016: flashsale-service
  "ITEM_NOT_FOUND",
  "SESSION_NOT_STARTED",
  "SESSION_ENDED",
  "ITEM_WITHDRAWN",
  "LIMIT_EXCEEDED",
  "ALREADY_RESERVED",
  "SOLD_OUT",
  "PURCHASE_BUSY",
  "RESERVATION_UNAVAILABLE",
  // 017: restaurant-service, trạng thái nhận đơn
  "RESTAURANT_STATE_INVALID",
  // 017: flashsale-service, chủ quán đăng ký món
  "SESSION_NOT_FOUND",
  "SESSION_NOT_SCHEDULED",
  "ITEM_ALREADY_REGISTERED",
  // 017: restaurant-service, món và danh mục của quán
  "STALE_VERSION",
  "DISH_LOCKED",
  "DISH_REMOVED",
  "PAYLOAD_TOO_LARGE",
  "CATEGORY_NAME_TAKEN",
  "CATEGORY_NOT_FOUND",
  "CATEGORY_LIST_CHANGED",
  // 017: restaurant-service, hồ sơ quán
  "RESTAURANT_ALREADY_EXISTS",
  "RESTAURANT_LOCKED",
  "DOCUMENT_LOCKED",
  "DOCUMENTS_REJECTED",
  "DOCUMENT_NOT_FOUND",
  "DOCUMENT_FILE_MISSING",
  // 018: restaurant-service, quản trị viên duyệt
  "ALREADY_PROCESSED",
  "DOCUMENTS_NOT_APPROVED",
  "DISH_STATE_INVALID",
  "IMAGE_FILE_MISSING",
  // 018: flashsale-service, quản trị viên quản lý phiên và duyệt đăng ký
  "SESSION_OVERLAP",
  "VERSION_CONFLICT",
  "ITEM_ALREADY_REVIEWED",
  // 018: payment-service, chạy lại lệnh hoàn tiền
  "REFUND_NOT_FAILED",
  "REFUND_NOT_FOUND",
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
  // `500`, `PAYMENT_METHOD_NOT_SUPPORTED` (giao diện chỉ gửi COD hoặc VNPAY; mã này không còn phát ra) và mã lạ:
  // câu ngoài dự kiến.
  if (error.status === 500 || error.code === "PAYMENT_METHOD_NOT_SUPPORTED") return UNEXPECTED
  if (error.code !== undefined && !KNOWN_CODES.has(error.code)) return UNEXPECTED
  return undefined
}

/** Lấy liên kết thanh toán (contracts/error-messages-delta.md mục 1). Câu không nói "đặt lại", "giỏ hàng" (SC-006). */
function paymentMessage(error: ApiError): string | undefined {
  if (error.kind === "network") return "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm Thử lại"
  if (error.kind === "timeout") return "Hệ thống phản hồi quá chậm. Bấm Thử lại"
  switch (error.code) {
    case "PAYMENT_NOT_FOUND":
      return "Không tìm thấy thanh toán của đơn này."
    case "PAYMENT_NOT_ONLINE":
      return "Đơn này thanh toán khi nhận hàng, không cần thanh toán trực tuyến."
    case "PAYMENT_NOT_PENDING":
      return "Đơn này không còn chờ thanh toán (đơn đã được thanh toán hoặc đã hủy)."
    case "PAYMENT_EXPIRED":
      return "Đã quá hạn thanh toán của đơn này. Đơn sẽ tự hủy."
    case "PAYMENT_NOT_CONFIGURED":
      return "Cổng thanh toán đang bảo trì, vui lòng thử lại sau ít phút."
    case "TOO_MANY_REQUESTS":
    case "UNAUTHENTICATED":
    case "FORBIDDEN":
      return undefined
    default:
      break
  }
  if (error.status === 429) return undefined
  if (error.status !== undefined && error.status >= 500) return UNEXPECTED
  if (error.code !== undefined && !KNOWN_CODES.has(error.code)) return UNEXPECTED
  return undefined
}

/** Đọc trạng thái thanh toán (mục 2). Mạng, hết giờ, 429, 5xx: câu của `messageFor`. */
function paymentStatusMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "PAYMENT_NOT_FOUND":
      return "Không tìm thấy thanh toán của đơn này."
    case "FORBIDDEN":
      return "Bạn không có quyền xem thanh toán này."
    default:
      return undefined
  }
}

/** Đường Mock (mục 3). `404 NOT_FOUND` nghĩa là đường không tồn tại vì payment-service chạy chế độ vnpay. */
function mockPaymentMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "NOT_FOUND":
      return "Cổng thanh toán thử nghiệm không bật. Hệ thống đang dùng cổng thanh toán thật."
    case "PAYMENT_NOT_FOUND":
      return "Không tìm thấy thanh toán của đơn này."
    case "PAYMENT_NOT_PENDING":
      return "Giao dịch này đã được xử lý hoặc không còn chờ thanh toán."
    case "PAYMENT_EXPIRED":
      return "Giao dịch đã quá hạn thanh toán."
    case "PAYMENT_NOT_ONLINE":
      return "Đơn này thanh toán khi nhận hàng."
    case "PAYMENT_NOT_CONFIGURED":
      return "Cổng thanh toán thử nghiệm chưa được cấu hình."
    default:
      return undefined
  }
}

/** Giữ suất Flash Sale. `VALIDATION_ERROR` do biểu mẫu gắn vào từng ô; ở đây chỉ còn câu chung. */
function flashSaleMessage(error: ApiError): string | undefined {
  if (error.kind === "network") return "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."
  if (error.kind === "timeout") return "Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả."
  if (error.status === 429 || error.code === "TOO_MANY_REQUESTS") return "Bạn bấm hơi nhanh. Chờ vài giây rồi thử lại."
  switch (error.code) {
    case "ITEM_NOT_FOUND":
      return "Không tìm thấy món Flash Sale này."
    case "SESSION_NOT_STARTED":
      return "Phiên chưa mở. Chờ tới giờ mở rồi bấm lại."
    case "SESSION_ENDED":
      return "Phiên đã kết thúc."
    case "ITEM_WITHDRAWN":
      return "Món này đã ngừng bán trong phiên."
    case "LIMIT_EXCEEDED":
      return "Số lượng vượt mức tối đa cho mỗi khách. Giảm số lượng rồi thử lại."
    case "ALREADY_RESERVED":
      return "Bạn đã giữ suất món này rồi."
    case "SOLD_OUT":
      return "Không còn đủ suất."
    case "PURCHASE_BUSY":
      return "Đang có nhiều người mua cùng lúc. Thử lại sau vài giây."
    case "RESERVATION_UNAVAILABLE":
      return "Chưa giữ được suất. Bấm lại để thử lần nữa."
    // Gateway: chưa kiểm được token vì Redis chậm, hoặc service phía sau đang tắt. Không nói là do đông người mua.
    case "SERVICE_UNAVAILABLE":
      return "Hệ thống đang bận. Thử lại sau vài giây."
    default:
      break
  }
  if (error.status !== undefined && error.status >= 500) return UNEXPECTED
  if (error.code !== undefined && !KNOWN_CODES.has(error.code)) return UNEXPECTED
  return undefined
}

/** Hình dạng `details` của `INVALID_STATUS_TRANSITION`. */
const transitionDetailsSchema = z.object({ currentStatus: currentStatusSchema })

/** Đơn đã sang trạng thái khác khi quán định thao tác: câu thông tin, không phải lỗi. `undefined`: không rõ trạng thái. */
export function orderMovedMessage(status: OrderStatus | undefined): string {
  if (status === undefined) return "Đơn vừa đổi trạng thái."
  if (status === "CANCELLED") return "Đơn này đã bị hủy nên không thao tác được nữa."
  return `Đơn đã ở trạng thái "${getStatusInfo("order", status).label}".`
}

/** Mất mạng và hết giờ chờ của mọi thao tác ở khu chủ quán và khu quản trị. */
function merchantTransportMessage(error: ApiError): string | undefined {
  if (error.kind === "network") return "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."
  if (error.kind === "timeout") return "Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả."
  return undefined
}

function merchantOrderMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "INVALID_STATUS_TRANSITION":
      return orderMovedMessage(readDetails(error, transitionDetailsSchema)?.currentStatus)
    case "ORDER_NOT_FOUND":
    case "FORBIDDEN":
      return "Không tìm thấy đơn này trong quán của bạn."
    case "VALIDATION_ERROR":
      return fieldMessage(error, "reason")
    default:
      return merchantTransportMessage(error)
  }
}

function merchantRestaurantMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "RESTAURANT_STATE_INVALID":
      return "Quán được duyệt rồi mới nhận đơn được."
    case "RESTAURANT_NOT_FOUND":
      return "Bạn chưa khai hồ sơ quán."
    default:
      return merchantTransportMessage(error)
  }
}

/** Đăng ký món Flash Sale. `VALIDATION_ERROR` do biểu mẫu gắn vào từng ô. */
function merchantFlashSaleMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "SESSION_NOT_FOUND":
    case "SESSION_NOT_SCHEDULED":
      return "Phiên này không còn nhận đăng ký."
    case "ITEM_ALREADY_REGISTERED":
      return "Món này đã được đăng ký trong phiên."
    case "DISH_NOT_FOUND":
      return "Không đăng ký được món này. Món có thể vừa bị gỡ hoặc đang chờ duyệt lại."
    case "RESTAURANT_SERVICE_UNAVAILABLE":
      return "Chưa kiểm tra được món. Thử lại sau ít phút."
    default:
      return merchantTransportMessage(error)
  }
}

/** Vì sao món không sửa được; dùng cả khi máy chủ từ chối lẫn khi trang tự khóa theo trạng thái. */
export const DISH_LOCK_MESSAGES = {
  PENDING: "Món đang chờ duyệt nên chưa sửa được.",
  REMOVED: "Món đã bị gỡ nên không sửa được. Hãy tạo món mới.",
} as const

function merchantDishMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "STALE_VERSION":
      return "Món vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."
    case "DISH_LOCKED":
      return DISH_LOCK_MESSAGES.PENDING
    case "DISH_REMOVED":
      return DISH_LOCK_MESSAGES.REMOVED
    case "DISH_NOT_FOUND":
      return "Không tìm thấy món này. Món có thể đã bị xóa."
    case "PAYLOAD_TOO_LARGE":
      return "Ảnh quá lớn. Chọn ảnh tối đa 5 MB."
    case "VALIDATION_ERROR":
      return fieldMessage(error)
    default:
      return merchantTransportMessage(error)
  }
}

function merchantCategoryMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "CATEGORY_NAME_TAKEN":
      return "Đã có danh mục tên này."
    case "CATEGORY_NOT_FOUND":
      return "Danh mục này không còn nữa."
    case "CATEGORY_LIST_CHANGED":
      return "Danh mục vừa thay đổi ở nơi khác. Đã tải lại, hãy sắp xếp lại."
    case "VALIDATION_ERROR":
      return fieldMessage(error)
    default:
      return merchantTransportMessage(error)
  }
}

function merchantProfileMessage(error: ApiError, upload: UploadRule): string | undefined {
  switch (error.code) {
    case "STALE_VERSION":
      return "Hồ sơ vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."
    case "RESTAURANT_LOCKED":
      return "Hồ sơ đang chờ duyệt nên chưa sửa được."
    case "RESTAURANT_STATE_INVALID":
      return "Hồ sơ vừa đổi trạng thái."
    case "RESTAURANT_NOT_FOUND":
      return "Bạn chưa khai hồ sơ quán."
    case "DOCUMENT_LOCKED":
      return "Giấy này đã được duyệt, không cần nộp lại."
    case "DOCUMENTS_REJECTED":
      return "Còn giấy bị từ chối. Thay giấy rồi gửi lại."
    case "DOCUMENT_NOT_FOUND":
      return "Không tìm thấy giấy này."
    case "DOCUMENT_FILE_MISSING":
      return "Không đọc được tệp này."
    case "PAYLOAD_TOO_LARGE":
      return upload.tooLarge
    case "VALIDATION_ERROR":
      return fieldMessage(error)
    default:
      return merchantTransportMessage(error)
  }
}

/** Người khác vừa xử lý; dùng cả khi máy chủ báo lẫn khi trang tự thấy lúc tải lại. */
export const ADMIN_ALREADY_PROCESSED = "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."

function adminRestaurantMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "ALREADY_PROCESSED":
      return ADMIN_ALREADY_PROCESSED
    case "RESTAURANT_STATE_INVALID":
      return "Hồ sơ đang bị từ chối. Chờ chủ quán gửi lại rồi mới xử lý giấy được."
    case "DOCUMENTS_NOT_APPROVED":
      return "Còn giấy chưa được duyệt nên chưa duyệt được hồ sơ."
    case "RESTAURANT_NOT_FOUND":
      return "Không tìm thấy quán này."
    case "DOCUMENT_NOT_FOUND":
      return "Không tìm thấy giấy này."
    case "DOCUMENT_FILE_MISSING":
      return "Không đọc được tệp này."
    case "VALIDATION_ERROR":
      return fieldMessage(error, "reason")
    default:
      return merchantTransportMessage(error)
  }
}

function adminDishMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "ALREADY_PROCESSED":
      return ADMIN_ALREADY_PROCESSED
    case "DISH_STATE_INVALID":
      return "Chỉ gỡ được món đã duyệt."
    case "DISH_NOT_FOUND":
      return "Không tìm thấy món này. Món có thể đã bị chủ quán xóa."
    case "RESTAURANT_NOT_FOUND":
      return "Không tìm thấy quán này."
    case "IMAGE_FILE_MISSING":
      return "Không đọc được ảnh món này."
    case "VALIDATION_ERROR":
      return fieldMessage(error, "reason")
    default:
      return merchantTransportMessage(error)
  }
}

/** Hình dạng `details` của `SESSION_OVERLAP`; không có khi phiên bị chồng vừa biến mất. */
export const overlapDetailsSchema = z.object({ overlapping: z.object({ name: z.string(), startAt: z.string(), endAt: z.string() }) })

/** Phiên đã mở, kết thúc hoặc bị hủy; dùng cả khi máy chủ báo lẫn khi trang tự thấy lúc tải lại. */
export const SESSION_NOT_SCHEDULED_TEXT = "Phiên không còn ở trạng thái sắp diễn ra nên không làm được việc này."

function adminFlashSaleMessage(error: ApiError): string | undefined {
  switch (error.code) {
    case "SESSION_OVERLAP": {
      const other = readDetails(error, overlapDetailsSchema)?.overlapping
      return other ? `Khung giờ trùng với phiên ${other.name} (${sessionWindow(other.startAt, other.endAt)}).` : "Khung giờ trùng với phiên khác."
    }
    case "VERSION_CONFLICT":
      return "Phiên vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."
    case "SESSION_NOT_SCHEDULED":
      return SESSION_NOT_SCHEDULED_TEXT
    case "SESSION_NOT_FOUND":
      return "Không tìm thấy phiên này."
    case "ITEM_ALREADY_REVIEWED":
      return ADMIN_ALREADY_PROCESSED
    case "ITEM_NOT_FOUND":
      return "Không tìm thấy đăng ký này."
    case "VALIDATION_ERROR":
      return fieldMessage(error, "reason")
    default:
      return merchantTransportMessage(error)
  }
}

/** Hình dạng `details` của `REFUND_NOT_FAILED`. */
const refundDetailsSchema = z.object({ currentStatus: z.enum(["PENDING", "SUCCESS"]) })

/** Chạy lại lệnh hoàn tiền. Mất phản hồi thì lệnh có thể vẫn đang chạy: không nói là thất bại, không mời bấm lại ngay. */
function adminRefundMessage(error: ApiError): string | undefined {
  if (error.kind !== "http" || (error.status !== undefined && error.status >= 500)) {
    return "Chưa rõ kết quả. Kiểm tra lại danh sách trước khi bấm lần nữa."
  }
  switch (error.code) {
    case "REFUND_NOT_FAILED":
      switch (readDetails(error, refundDetailsSchema)?.currentStatus) {
        case "SUCCESS":
          return "Đơn này đã được hoàn tiền."
        case "PENDING":
          return "Đơn này đang được hoàn tiền."
        default:
          return ADMIN_ALREADY_PROCESSED
      }
    case "REFUND_NOT_FOUND":
      return "Không tìm thấy lệnh hoàn này."
    default:
      return undefined
  }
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
    case "payment":
      message = paymentMessage(error)
      break
    case "paymentStatus":
      message = paymentStatusMessage(error)
      break
    case "mockPayment":
      message = mockPaymentMessage(error)
      break
    case "flashSale":
      message = flashSaleMessage(error)
      break
    case "merchantOrder":
      message = merchantOrderMessage(error)
      break
    case "merchantRestaurant":
      message = merchantRestaurantMessage(error)
      break
    case "merchantFlashSale":
      message = merchantFlashSaleMessage(error)
      break
    case "merchantDish":
      message = merchantDishMessage(error)
      break
    case "merchantCategory":
      message = merchantCategoryMessage(error)
      break
    case "merchantProfile":
      message = merchantProfileMessage(error, DOCUMENT_UPLOAD)
      break
    case "merchantProfileImage":
      message = merchantProfileMessage(error, IMAGE_UPLOAD)
      break
    case "adminRestaurant":
      message = adminRestaurantMessage(error)
      break
    case "adminDish":
      message = adminDishMessage(error)
      break
    case "adminFlashSale":
      message = adminFlashSaleMessage(error)
      break
    case "adminRefund":
      message = adminRefundMessage(error)
      break
  }
  if (message === undefined) {
    if (error.code === "ORDER_NOT_FOUND") message = "Không tìm thấy đơn"
    else if (error.code === "FORBIDDEN") message = "Bạn không có quyền thực hiện thao tác này"
  }
  const result = message?.trim() ? message : fallback(error)
  return result.trim() ? result : "Đã xảy ra lỗi, vui lòng thử lại"
}
