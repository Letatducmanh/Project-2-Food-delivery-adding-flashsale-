/**
 * Nguồn chuẩn của ánh xạ nhãn tiếng Việt và tông màu huy hiệu (32 nhãn + 5 lý do hủy + 2 phương thức thanh toán).
 * Tính năng 009 thêm domain `operating` (2) và `orderPayment` (3), cùng `PAYMENT_METHOD_LABELS`.
 * Tính năng 012 thêm domain `refund` (3: refunds.status).
 * Khóa đúng như giá trị trong cơ sở dữ liệu. Màu của từng tông nằm ở styles/theme.css.
 * Cùng một loại trạng thái luôn cùng một tông ở mọi trang.
 */

export type StatusTone = "warning" | "info-light" | "info" | "success" | "neutral" | "danger"

export type StatusDomain =
  | "order"
  | "approval"
  | "flashSaleItem"
  | "flashSaleSession"
  | "payment"
  | "operating"
  | "orderPayment"
  | "refund"

export interface StatusInfo {
  label: string
  tone: StatusTone
}

export const STATUS_MAP: Record<StatusDomain, Record<string, StatusInfo>> = {
  // orders.status (7)
  order: {
    PENDING_PAYMENT: { label: "Chờ thanh toán", tone: "warning" },
    PENDING_CONFIRMATION: { label: "Chờ quán xác nhận", tone: "warning" },
    CONFIRMED: { label: "Quán đã xác nhận", tone: "info-light" },
    PREPARING: { label: "Đang chuẩn bị", tone: "info-light" },
    DELIVERING: { label: "Đang giao", tone: "info" },
    COMPLETED: { label: "Hoàn tất", tone: "success" },
    // P6: huy hiệu "Đã hủy" màu xám (đỏ dành cho lỗi, từ chối, thất bại)
    CANCELLED: { label: "Đã hủy", tone: "neutral" },
  },
  // Duyệt nhà hàng, món (4)
  approval: {
    PENDING: { label: "Chờ duyệt", tone: "warning" },
    APPROVED: { label: "Đã duyệt", tone: "success" },
    REJECTED: { label: "Bị từ chối", tone: "danger" },
    REMOVED: { label: "Đã bị gỡ", tone: "neutral" },
  },
  // flash_sale_items.status (4)
  flashSaleItem: {
    PENDING: { label: "Chờ duyệt", tone: "warning" },
    APPROVED: { label: "Được bán", tone: "success" },
    REJECTED: { label: "Bị từ chối", tone: "danger" },
    REMOVED: { label: "Đã gỡ khỏi phiên", tone: "neutral" },
  },
  // flash_sale_sessions.status (4)
  flashSaleSession: {
    SCHEDULED: { label: "Sắp diễn ra", tone: "info-light" },
    ACTIVE: { label: "Đang diễn ra", tone: "success" },
    ENDED: { label: "Đã kết thúc", tone: "neutral" },
    CANCELLED: { label: "Đã hủy", tone: "neutral" },
  },
  // payments.status (5)
  payment: {
    PENDING: { label: "Chờ thanh toán", tone: "warning" },
    PAID: { label: "Đã thanh toán", tone: "success" },
    FAILED: { label: "Thất bại", tone: "danger" },
    CANCELLED: { label: "Đã hủy", tone: "neutral" },
    REFUNDED: { label: "Đã hoàn tiền", tone: "info-light" },
  },
  // restaurants.operating_status (2), tính năng 009
  operating: {
    OPEN: { label: "Đang mở", tone: "success" },
    PAUSED: { label: "Tạm nghỉ", tone: "neutral" },
  },
  // orders.payment_status (3), tính năng 009
  orderPayment: {
    UNPAID: { label: "Chưa thanh toán", tone: "warning" },
    PAID: { label: "Đã thanh toán", tone: "success" },
    REFUNDED: { label: "Đã hoàn tiền", tone: "info-light" },
  },
  // refunds.status (3), tính năng 012. FAILED nghĩa là "tiền đã nhận, chưa hoàn được" nên dùng tông lỗi.
  refund: {
    PENDING: { label: "Đang hoàn tiền", tone: "info-light" },
    SUCCESS: { label: "Đã hoàn tiền", tone: "info-light" },
    FAILED: { label: "Chưa hoàn được", tone: "danger" },
  },
}

/** Tên nhóm hiển thị trên trang dev. */
export const STATUS_DOMAIN_TITLES: Record<StatusDomain, string> = {
  order: "Đơn hàng (orders.status)",
  approval: "Duyệt nhà hàng, món",
  flashSaleItem: "Đăng ký Flash Sale (flash_sale_items.status)",
  flashSaleSession: "Phiên Flash Sale (flash_sale_sessions.status)",
  payment: "Thanh toán (payments.status)",
  operating: "Mở cửa của quán (restaurants.operating_status)",
  orderPayment: "Thanh toán của đơn (orders.payment_status)",
  refund: "Hoàn tiền (refunds.status)",
}

/** Phương thức thanh toán (orders.payment_method): chữ thường, không phải huy hiệu. */
export const PAYMENT_METHOD_LABELS: Record<string, string> = {
  COD: "Thanh toán khi nhận hàng (COD)",
  VNPAY: "VNPay",
}

/** Lý do hủy đơn (orders.cancel_reason): chữ thường, không phải huy hiệu. */
export const CANCEL_REASON_LABELS: Record<string, string> = {
  CUSTOMER_CANCELLED: "Bạn đã hủy đơn",
  RESTAURANT_REJECTED: "Quán đã từ chối đơn",
  PAYMENT_FAILED: "Thanh toán thất bại",
  PAYMENT_TIMEOUT: "Quá hạn thanh toán",
  CONFIRMATION_TIMEOUT: "Quán không xác nhận kịp",
}

/** Lý do hủy nhìn từ phía quán (017). Bảng trên viết cho khách ("Bạn đã hủy đơn") nên dùng cho quán sẽ sai nghĩa. */
export const MERCHANT_CANCEL_REASON_LABELS: Record<string, string> = {
  CUSTOMER_CANCELLED: "Khách đã hủy đơn",
  RESTAURANT_REJECTED: "Bạn đã từ chối đơn",
  CONFIRMATION_TIMEOUT: "Quá hạn xác nhận",
  PAYMENT_FAILED: "Khách thanh toán không thành công",
  PAYMENT_TIMEOUT: "Khách quá hạn thanh toán",
}

/** Lý do hoàn tiền (refunds.reason), nhìn từ phía quản trị viên (018): chữ thường, không phải huy hiệu. */
export const REFUND_REASON_LABELS: Record<string, string> = {
  CUSTOMER_CANCELLED: "Khách hủy đơn",
  RESTAURANT_REJECTED: "Quán từ chối đơn",
  CONFIRMATION_TIMEOUT: "Quán không xác nhận kịp",
  LATE_PAYMENT: "Tiền về sau khi đơn đã hủy",
}

/** Giá trị lạ: hiển thị nguyên chuỗi với tông trung tính, không báo lỗi. */
export function getStatusInfo(domain: StatusDomain, value: string): StatusInfo {
  return STATUS_MAP[domain][value] ?? { label: value, tone: "neutral" }
}
