import type { AdminDishView, AdminRestaurantDishItem, PendingDishItem } from "@/features/admin-dishes/api/types"
import type { AdminRegistration, AdminSession, SessionDraft } from "@/features/admin-flash-sale/api/types"
import type { RefundStatus, RefundView } from "@/features/admin-refunds/api/types"
import type { PendingDocumentsItem, PendingRestaurantItem } from "@/features/admin-restaurants/api/types"
import type { DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import type { RestaurantSummary } from "@/features/restaurants/api/types"

// Máy chủ giả cho khu quản trị: giữ trạng thái và trả lời theo đúng luật của AdminReviewService, AdminDishService
// (restaurant-service), SessionService, ItemReviewService (flashsale-service) và RefundAdminService (payment-service).
// Chỉ nhập kiểu, để chạy được cả ngoài Vitest (chụp ảnh với phản hồi giả).

export const ADMIN_ID = 1
/** Quản trị viên khác. */
export const OTHER_ADMIN_ID = 9
/** Lúc máy chủ giả ghi mọi quyết định: 28/12/2026 11:05 giờ Việt Nam. */
export const REVIEWED_AT = "2026-12-28T04:05:00Z"

export interface AdminReply {
  status: number
  data: unknown
}

/** Dữ liệu của lượt 3; `sessionStatus` của đăng ký luôn lấy theo phiên. */
export interface AdminServerExtra {
  sessions?: AdminSession[]
  registrations?: AdminRegistration[]
  refunds?: RefundView[]
}

export interface AdminServer extends Required<AdminServerExtra> {
  restaurants: RestaurantView[]
  /** Bỏ một phần tử là chủ quán đã xóa món đó. */
  dishes: AdminDishView[]
  /** Cổng thanh toán trả lời gì khi chạy lại một lệnh hoàn. `PENDING`: bộ quét đã giành lệnh trước. */
  gateway: { result: RefundStatus; error: string }
  /** `undefined`: không phải đường của khu này. `path` không có phần truy vấn. */
  handle(method: string, path: string, params: Record<string, unknown>, body: unknown, adminId?: number): AdminReply | undefined
}

const ok = (data: unknown): AdminReply => ({ status: 200, data })
const fail = (status: number, code: string, extra: object = {}): AdminReply => ({
  status,
  data: { code, message: "câu máy chủ", traceId: "0b1c6e0e", ...extra },
})

const HAS_OFFSET = /(Z|[+-]\d{2}:\d{2})$/

export function createAdminServer(
  restaurants: RestaurantView[],
  dishes: AdminDishView[] = [],
  { sessions = [], registrations = [], refunds = [] }: AdminServerExtra = {}
): AdminServer {
  const gateway: AdminServer["gateway"] = { result: "SUCCESS", error: "vnp_ResponseCode 94" }
  const visible = (restaurant: RestaurantView) => restaurant.documents.filter((row) => row.status !== "SUPERSEDED")
  const view = (restaurant: RestaurantView) => structuredClone({ ...restaurant, documents: visible(restaurant) })

  function paged<T>(rows: T[], params: Record<string, unknown>) {
    const page = Number(params.page ?? 0)
    const size = Number(params.size ?? 20)
    return ok({ content: rows.slice(page * size, (page + 1) * size), page, size, totalElements: rows.length, totalPages: Math.ceil(rows.length / size) })
  }

  function pending(): PendingRestaurantItem[] {
    return restaurants
      .filter((row) => row.approvalStatus === "PENDING")
      .sort((a, b) => a.submittedAt.localeCompare(b.submittedAt) || a.id - b.id)
      .map((row) => {
        const count = (status: DocumentView["status"]) => row.documents.filter((document) => document.status === status).length
        return {
          id: row.id,
          name: row.name,
          ownerId: row.ownerId,
          province: row.province,
          submittedAt: row.submittedAt,
          documentCounts: { pending: count("PENDING"), approved: count("APPROVED"), rejected: count("REJECTED") },
        }
      })
  }

  function pendingDocuments(): PendingDocumentsItem[] {
    return restaurants
      .filter((row) => row.approvalStatus === "APPROVED" && row.documents.some((document) => document.status === "PENDING"))
      .map((row) => {
        const waiting = row.documents.filter((document) => document.status === "PENDING").sort((a, b) => a.uploadedAt.localeCompare(b.uploadedAt))
        return { id: row.id, name: row.name, ownerId: row.ownerId, oldestPendingAt: waiting[0].uploadedAt, pendingDocuments: structuredClone(waiting) }
      })
      .sort((a, b) => a.oldestPendingAt.localeCompare(b.oldestPendingAt) || a.id - b.id)
  }

  const invalidReason = () =>
    fail(400, "VALIDATION_ERROR", { errors: [{ field: "reason", message: "Lý do là bắt buộc, không được để trống và tối đa 500 ký tự" }] })

  function pendingDishes(): PendingDishItem[] {
    return dishes
      .filter((row) => row.approvalStatus === "PENDING")
      .sort((a, b) => a.submittedAt.localeCompare(b.submittedAt) || a.id - b.id)
      .map(({ id, name, price, restaurant, submittedAt, requestType }) => ({
        id,
        name,
        price,
        restaurantId: restaurant.id,
        restaurantName: restaurant.name,
        submittedAt,
        requestType,
      }))
  }

  function dishesOf(restaurantId: number, status: unknown): AdminRestaurantDishItem[] {
    return dishes
      .filter((row) => row.restaurant.id === restaurantId && (status === undefined || row.approvalStatus === status))
      .sort((a, b) => a.id - b.id)
      .map(({ id, name, price, approvalStatus, available, updatedAt }) => ({ id, name, price, approvalStatus, available, updatedAt }))
  }

  /** Danh sách công khai: chỉ quán đã duyệt, tìm theo tên. */
  function publicRestaurants(q: unknown): RestaurantSummary[] {
    return restaurants
      .filter((row) => row.approvalStatus === "APPROVED" && (typeof q !== "string" || row.name.toLowerCase().includes(q.toLowerCase())))
      .map((row) => ({
        id: row.id,
        name: row.name,
        cuisines: row.cuisines.map(({ id, name, slug }) => ({ id, name, slug })),
        ratingAvg: 0,
        ratingCount: 0,
        deliveryFee: row.deliveryFee,
        operatingStatus: row.operatingStatus,
        hasLogo: row.hasLogo,
      }))
  }

  function handleDish(target: string, action: string | undefined, reason: string, adminId: number): AdminReply {
    if ((action === "reject" || action === "remove") && (reason === "" || reason.length > 500)) return invalidReason()
    const dish = dishes.find((row) => row.id === Number(target))
    if (!dish) return fail(404, "DISH_NOT_FOUND")
    if (!action) return ok(structuredClone(dish))
    if (action === "image") return ok(new Blob([`ảnh ${dish.id} ${dish.submittedAt}`], { type: "image/jpeg" }))
    if (action === "remove") {
      if (dish.approvalStatus === "REMOVED") return fail(409, "ALREADY_PROCESSED")
      if (dish.approvalStatus !== "APPROVED") return fail(409, "DISH_STATE_INVALID")
      dish.approvalStatus = "REMOVED"
    } else {
      if (dish.approvalStatus !== "PENDING") return fail(409, "ALREADY_PROCESSED")
      dish.approvalStatus = action === "approve" ? "APPROVED" : "REJECTED"
    }
    decide(dish, action === "approve", reason, adminId)
    dish.updatedAt = REVIEWED_AT
    return ok(structuredClone(dish))
  }

  function decide(row: RestaurantView | DocumentView | AdminDishView, approve: boolean, reason: string, adminId: number) {
    row.reviewNote = approve ? null : reason
    row.reviewedBy = adminId
    row.reviewedAt = REVIEWED_AT
  }

  const time = (iso: string) => new Date(iso).getTime()
  const invalid = (errors: Array<{ field: string; message: string }>) => fail(400, "VALIDATION_ERROR", { message: "Dữ liệu không hợp lệ", errors })

  function sessionErrors({ name, startAt, endAt }: SessionDraft) {
    const errors: Array<{ field: string; message: string }> = []
    const start = HAS_OFFSET.test(startAt) ? time(startAt) : NaN
    const end = HAS_OFFSET.test(endAt) ? time(endAt) : NaN
    const length = [...name.trim()].length
    if (length < 1 || length > 100) errors.push({ field: "name", message: "Tên phiên phải từ 1 đến 100 ký tự" })
    if (Number.isNaN(start)) errors.push({ field: "startAt", message: "Giờ bắt đầu phải theo ISO-8601 và có múi giờ" })
    else if (start <= time(REVIEWED_AT)) errors.push({ field: "startAt", message: "Giờ bắt đầu phải ở tương lai" })
    if (Number.isNaN(end)) errors.push({ field: "endAt", message: "Giờ kết thúc phải theo ISO-8601 và có múi giờ" })
    else if (end <= start) errors.push({ field: "endAt", message: "Giờ kết thúc phải sau giờ bắt đầu" })
    return errors
  }

  /** Nửa khoảng: chạm đầu mút không phải là chồng. */
  function overlap({ startAt, endAt }: SessionDraft, selfId?: number) {
    const other = sessions.find(
      (row) => row.id !== selfId && row.status !== "CANCELLED" && time(row.startAt) < time(endAt) && time(startAt) < time(row.endAt)
    )
    if (!other) return undefined
    const overlapping = { id: other.id, name: other.name, startAt: other.startAt, endAt: other.endAt }
    return fail(409, "SESSION_OVERLAP", { details: { overlapping } })
  }

  const utc = (iso: string) => new Date(iso).toISOString().replace(".000Z", "Z")
  const written = ({ name, startAt, endAt }: SessionDraft) => ({ name: name.trim(), startAt: utc(startAt), endAt: utc(endAt), updatedAt: REVIEWED_AT })

  function scheduledAt(id: number, version: unknown): AdminReply | AdminSession {
    const session = sessions.find((row) => row.id === id)
    if (!session) return fail(404, "SESSION_NOT_FOUND")
    if (session.status !== "SCHEDULED") return fail(409, "SESSION_NOT_SCHEDULED", { details: { currentStatus: session.status } })
    return session.version === version ? session : fail(409, "VERSION_CONFLICT")
  }

  function handleSession(method: string, id: number | undefined, action: string | undefined, params: Record<string, unknown>, body: unknown, reason: string) {
    if (method === "GET" && id === undefined) {
      const { status } = params
      const ascending = status === "SCHEDULED" || status === "ACTIVE"
      const rows = sessions.filter((row) => status === undefined || row.status === status)
      rows.sort((a, b) => (time(a.startAt) - time(b.startAt) || a.id - b.id) * (ascending ? 1 : -1))
      return paged(structuredClone(rows), params)
    }
    if (method === "GET") {
      if (!sessions.some((row) => row.id === id)) return fail(404, "SESSION_NOT_FOUND")
      return paged(
        registrations
          .filter((row) => row.sessionId === id && (params.status === undefined || row.status === params.status))
          .sort((a, b) => a.id - b.id)
          .map(itemView),
        params
      )
    }
    if (action === "cancel") {
      const { version } = body as { version: number }
      if ([...reason].length < 1 || [...reason].length > 255) return invalid([{ field: "reason", message: "Lý do hủy phải từ 1 đến 255 ký tự" }])
      const session = scheduledAt(id as number, version)
      if (!("id" in session)) return session
      Object.assign(session, { status: "CANCELLED", cancelReason: reason, version: session.version + 1, updatedAt: REVIEWED_AT })
      return ok(structuredClone(session))
    }
    const draft = body as SessionDraft & { version?: number }
    const errors = sessionErrors(draft)
    if (errors.length > 0) return invalid(errors)
    if (id === undefined) {
      const refused = overlap(draft)
      if (refused) return refused
      const created: AdminSession = {
        id: Math.max(0, ...sessions.map((row) => row.id)) + 1,
        ...written(draft),
        status: "SCHEDULED",
        cancelReason: null,
        version: 0,
        createdAt: REVIEWED_AT,
      }
      sessions.push(created)
      return { status: 201, data: structuredClone(created) }
    }
    const session = scheduledAt(id, draft.version)
    if (!("id" in session)) return session
    const refused = overlap(draft, id)
    if (refused) return refused
    Object.assign(session, written(draft), { version: session.version + 1 })
    return ok(structuredClone(session))
  }

  const itemView = (row: AdminRegistration): AdminRegistration => {
    const session = sessions.find(({ id }) => id === row.sessionId)
    return structuredClone({ ...row, sessionStatus: session?.status ?? row.sessionStatus })
  }

  function handleItem(id: number, action: string, reason: string, adminId: number): AdminReply {
    if (action === "reject" && (reason === "" || [...reason].length > 500)) {
      return invalid([{ field: "reason", message: "Lý do từ chối phải từ 1 đến 500 ký tự" }])
    }
    const item = registrations.find((row) => row.id === id)
    if (!item) return fail(404, "ITEM_NOT_FOUND")
    const { sessionStatus } = itemView(item)
    if (sessionStatus !== "SCHEDULED") return fail(409, "SESSION_NOT_SCHEDULED", { details: { currentStatus: sessionStatus } })
    if (item.status !== "PENDING") return fail(409, "ITEM_ALREADY_REVIEWED", { details: { currentStatus: item.status } })
    item.status = action === "approve" ? "APPROVED" : "REJECTED"
    item.reviewNote = action === "approve" ? null : reason
    item.reviewedBy = adminId
    item.reviewedAt = REVIEWED_AT
    return ok(itemView(item))
  }

  function handleRefund(id: number | undefined, params: Record<string, unknown>): AdminReply {
    if (id === undefined) {
      const rows = refunds.filter((row) => row.status === (params.status ?? "FAILED"))
      rows.sort((a, b) => a.requestedAt.localeCompare(b.requestedAt) || a.refundId - b.refundId)
      return paged(structuredClone(rows), params)
    }
    const refund = refunds.find((row) => row.refundId === id)
    if (!refund) return fail(404, "REFUND_NOT_FOUND")
    if (refund.status !== "FAILED") return fail(409, "REFUND_NOT_FAILED", { details: { currentStatus: refund.status } })
    refund.status = gateway.result
    if (gateway.result === "FAILED") refund.lastError = gateway.error
    if (gateway.result === "SUCCESS") refund.completedAt = REVIEWED_AT
    return ok(structuredClone(refund))
  }

  return {
    restaurants,
    dishes,
    sessions,
    registrations,
    refunds,
    gateway,
    handle(method, path, params, body, adminId = ADMIN_ID) {
      const reason = String((body as { reason?: unknown } | undefined)?.reason ?? "").trim()
      const sessionMatch = /\/flashsale-service\/admin\/sessions(?:\/(\d+))?(?:\/(items|cancel))?$/.exec(path)
      if (sessionMatch) return handleSession(method, sessionMatch[1] ? Number(sessionMatch[1]) : undefined, sessionMatch[2], params, body, reason)
      const itemMatch = /\/flashsale-service\/admin\/items\/(\d+)\/(approve|reject)$/.exec(path)
      if (itemMatch) return handleItem(Number(itemMatch[1]), itemMatch[2], reason, adminId)
      const refundMatch = /\/payment-service\/admin\/refunds(?:\/(\d+)\/retry)?$/.exec(path)
      if (refundMatch) return handleRefund(refundMatch[1] ? Number(refundMatch[1]) : undefined, params)
      if (method === "GET" && path.endsWith("/restaurant-service/restaurants")) return paged(publicRestaurants(params.q), params)
      const ofRestaurant = /\/admin\/restaurants\/(\d+)\/dishes$/.exec(path)
      if (ofRestaurant) {
        const id = Number(ofRestaurant[1])
        return restaurants.some((row) => row.id === id) ? paged(dishesOf(id, params.status), params) : fail(404, "RESTAURANT_NOT_FOUND")
      }
      const dishMatch = /\/admin\/dishes\/([^/]+)(?:\/(approve|reject|remove|image))?$/.exec(path)
      if (dishMatch) return dishMatch[1] === "pending" ? paged(pendingDishes(), params) : handleDish(dishMatch[1], dishMatch[2], reason, adminId)

      const match = /\/admin\/restaurants\/([^/]+)(?:\/documents\/(\d+))?(?:\/(approve|reject|file))?$/.exec(path)
      if (!match) return undefined
      const [, target, documentId, action] = match
      if (method === "GET" && target === "pending") return paged(pending(), params)
      if (method === "GET" && target === "pending-documents") return paged(pendingDocuments(), params)

      const restaurant = restaurants.find((row) => row.id === Number(target))
      if (action === "reject" && (reason === "" || reason.length > 500)) return invalidReason()
      if (!restaurant) return fail(404, "RESTAURANT_NOT_FOUND")
      if (!action) return ok(view(restaurant))
      const approve = action === "approve"

      if (documentId !== undefined) {
        const document = restaurant.documents.find((row) => row.id === Number(documentId))
        if (!document) return fail(404, "DOCUMENT_NOT_FOUND")
        if (action === "file") return ok(new Blob(["%PDF-1.7"], { type: document.contentType }))
        if (restaurant.approvalStatus === "REJECTED") return fail(409, "RESTAURANT_STATE_INVALID")
        if (document.status !== "PENDING") return fail(409, "ALREADY_PROCESSED")
        if (approve) {
          for (const row of restaurant.documents) {
            if (row.docType === document.docType && row.status === "APPROVED") row.status = "SUPERSEDED"
          }
        }
        document.status = approve ? "APPROVED" : "REJECTED"
        decide(document, approve, reason, adminId)
        return ok(structuredClone(document))
      }

      if (restaurant.approvalStatus !== "PENDING") return fail(409, "ALREADY_PROCESSED")
      if (approve) {
        const approved = new Set(restaurant.documents.filter((row) => row.status === "APPROVED").map((row) => row.docType))
        if (approved.size < 2) return fail(409, "DOCUMENTS_NOT_APPROVED")
      }
      restaurant.approvalStatus = approve ? "APPROVED" : "REJECTED"
      decide(restaurant, approve, reason, adminId)
      return ok(view(restaurant))
    },
  }
}
