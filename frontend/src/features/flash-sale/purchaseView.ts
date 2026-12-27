import { z } from "zod"
import type { FlashSaleItem, FlashSaleSession } from "@/features/flash-sale/api/types"
import { parseReservationId } from "@/features/flash-sale/routeParams"
import { isSoldOut } from "@/features/flash-sale/sessionView"
import { readDetails } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"

const MAX_SUGGESTIONS = 2

export interface FoundItem {
  session: FlashSaleSession
  item: FlashSaleItem
}

/** Trang mua khi chưa mở biểu mẫu. */
export type EntryState = "open" | "upcoming" | "soldOut" | "ended" | "notLoaded" | "notFound"

/** Lý do khóa nút khi biểu mẫu đã mở. */
export type LockReason = "soldOut" | "ended" | "notLoaded" | "withdrawn"

export function findItem(sessions: FlashSaleSession[], itemId: number): FoundItem | undefined {
  for (const session of sessions) {
    const item = session.items.find((i) => i.itemId === itemId)
    if (item) return { session, item }
  }
  return undefined
}

/** `expired`: đã qua giờ kết thúc theo giờ máy chủ (máy chủ đóng phiên trễ vài giây). */
export function entryState(sessions: FlashSaleSession[], itemId: number, expired: boolean): EntryState {
  const found = findItem(sessions, itemId)
  if (!found) return sessions.some((s) => !s.itemsAvailable) ? "notLoaded" : "notFound"
  if (found.session.status === "SCHEDULED") return "upcoming"
  if (expired) return "ended"
  return isSoldOut(found.item) ? "soldOut" : "open"
}

/** So dữ liệu mới với món khách đang mua; `null` là vẫn gửi được. */
export function lockReason(sessions: FlashSaleSession[], known: FoundItem, expired: boolean): LockReason | null {
  const session = sessions.find((s) => s.sessionId === known.session.sessionId)
  if (!session || expired) return "ended"
  const item = session.items.find((i) => i.itemId === known.item.itemId)
  if (!item) return session.itemsAvailable ? "withdrawn" : "notLoaded"
  return isSoldOut(item) ? "soldOut" : null
}

/** Số lượng lớn nhất được chọn. Hết suất thì giữ mức của khách, vì khi đó nút gửi đã khóa. */
export function maxQuantity({ maxPerCustomer, remaining }: FlashSaleItem): number {
  return remaining !== undefined && remaining > 0 ? Math.min(maxPerCustomer, remaining) : maxPerCustomer
}

/** Món khác còn suất trong cùng phiên đang mở. */
export function otherItems(session: FlashSaleSession, itemId: number): FlashSaleItem[] {
  if (session.status !== "ACTIVE") return []
  return session.items.filter((i) => i.itemId !== itemId && !isSoldOut(i)).slice(0, MAX_SUGGESTIONS)
}

export type ReserveFailure =
  /** Lần gửi trước không rõ kết quả nhưng thật ra đã giữ được suất. */
  | { kind: "recovered"; reservationId: string }
  | { kind: "already"; reservationId?: string }
  | { kind: "soldOut" }
  | { kind: "closed"; reason: "ended" | "withdrawn" | "notFound" }
  | { kind: "failed" }

/** Gửi xong mà không biết máy chủ đã giữ suất hay chưa. */
export function isUnclear(error: ApiError): boolean {
  return error.kind !== "http" || (error.status ?? 0) >= 500
}

const reservationDetails = z.object({ reservationId: z.string() })

export function reserveFailure(error: ApiError, previousUnclear: boolean): ReserveFailure {
  switch (error.code) {
    case "ALREADY_RESERVED": {
      const reservationId = parseReservationId(readDetails(error, reservationDetails)?.reservationId)
      if (!reservationId) return { kind: "already" }
      return { kind: previousUnclear ? "recovered" : "already", reservationId }
    }
    case "SOLD_OUT":
      return { kind: "soldOut" }
    case "SESSION_ENDED":
      return { kind: "closed", reason: "ended" }
    case "ITEM_WITHDRAWN":
      return { kind: "closed", reason: "withdrawn" }
    case "ITEM_NOT_FOUND":
      return { kind: "closed", reason: "notFound" }
    default:
      return { kind: "failed" }
  }
}
