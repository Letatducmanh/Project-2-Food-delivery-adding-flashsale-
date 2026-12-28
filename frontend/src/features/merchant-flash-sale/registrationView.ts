import type { FlashSaleSession } from "@/features/flash-sale/api/types"
import type { MerchantSession, Registration } from "@/features/merchant-flash-sale/api/types"

/** Các dòng nhỏ dưới huy hiệu trạng thái của một đăng ký. */
export function registrationNotes({ status, sessionStatus, reviewNote }: Pick<Registration, "status" | "sessionStatus" | "reviewNote">): string[] {
  const notes: string[] = []
  if ((status === "REJECTED" || status === "REMOVED") && reviewNote) notes.push(`Lý do: ${reviewNote}`)
  if (sessionStatus === "CANCELLED") {
    notes.push("Phiên đã hủy nên món không được bán.")
  } else if (status === "PENDING" && sessionStatus !== "SCHEDULED") {
    notes.push("Phiên đã mở khi chưa duyệt nên món không được bán.")
  }
  return notes
}

export type SessionInfo = Pick<MerchantSession, "name" | "startAt" | "endAt">

/**
 * Tên và khung giờ theo mã phiên. API đăng ký không trả hai thứ này nên ghép từ phiên sắp mở (API chủ quán) và phiên đang
 * mở (API công khai). Nguồn nào chưa có hoặc lỗi thì bỏ qua.
 */
export function sessionDirectory(
  scheduled: MerchantSession[] | undefined,
  published: FlashSaleSession[] | undefined
): Map<number, SessionInfo> {
  return new Map<number, SessionInfo>([
    ...(published ?? []).map((session) => [session.sessionId, session] as const),
    ...(scheduled ?? []).map((session) => [session.id, session] as const),
  ])
}
