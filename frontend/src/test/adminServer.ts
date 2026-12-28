import type { AdminDishView, AdminRestaurantDishItem, PendingDishItem } from "@/features/admin-dishes/api/types"
import type { PendingDocumentsItem, PendingRestaurantItem } from "@/features/admin-restaurants/api/types"
import type { DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import type { RestaurantSummary } from "@/features/restaurants/api/types"

// restaurant-service giả cho khu quản trị: giữ trạng thái và trả lời theo đúng luật của AdminReviewService và AdminDishService.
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

export interface AdminServer {
  restaurants: RestaurantView[]
  /** Bỏ một phần tử là chủ quán đã xóa món đó. */
  dishes: AdminDishView[]
  /** `undefined`: không phải đường của khu này. `path` không có phần truy vấn. */
  handle(method: string, path: string, params: Record<string, unknown>, body: unknown, adminId?: number): AdminReply | undefined
}

const ok = (data: unknown): AdminReply => ({ status: 200, data })
const fail = (status: number, code: string, extra: object = {}): AdminReply => ({
  status,
  data: { code, message: "câu máy chủ", traceId: "0b1c6e0e", ...extra },
})

export function createAdminServer(restaurants: RestaurantView[], dishes: AdminDishView[] = []): AdminServer {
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

  return {
    restaurants,
    dishes,
    handle(method, path, params, body, adminId = ADMIN_ID) {
      const reason = String((body as { reason?: unknown } | undefined)?.reason ?? "").trim()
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
