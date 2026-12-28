import { z } from "zod"
import type { AdminSession, SessionDraft } from "@/features/admin-flash-sale/api/types"
import { toVietnamInput, toVietnamIso } from "@/features/admin-flash-sale/vietnamTime"
import { sessionWindow } from "@/features/flash-sale/sessionView"

/** Giá trị biểu mẫu phiên, dùng chung cho tạo và sửa. Hai ô giờ giữ nguyên giá trị của ô `datetime-local`. */
export interface SessionFormValues {
  name: string
  startAt: string
  endAt: string
}

export const EMPTY_SESSION_FORM: SessionFormValues = { name: "", startAt: "", endAt: "" }

export const SESSION_NAME_MAX = 100

/** Đếm như máy chủ: điểm mã sau khi bỏ khoảng trắng hai đầu. */
export function nameLength(name: string): number {
  return [...name.trim()].length
}

function nameError(name: string): string | undefined {
  const length = nameLength(name)
  if (length === 0) return "Nhập tên phiên"
  return length > SESSION_NAME_MAX ? `Tên phiên tối đa ${SESSION_NAME_MAX} ký tự` : undefined
}

function endError(start: string | null, end: string | null): string | undefined {
  if (end === null) return "Nhập giờ kết thúc"
  return start !== null && new Date(end) <= new Date(start) ? "Giờ kết thúc phải sau giờ bắt đầu" : undefined
}

/** Kiểm tại chỗ. "Phải ở tương lai" và chồng giờ là việc của máy chủ: giờ của máy này có thể sai. */
export const sessionFormSchema: z.ZodType<SessionFormValues, SessionFormValues> = z
  .object({ name: z.string(), startAt: z.string(), endAt: z.string() })
  .superRefine((values, context) => {
    const start = toVietnamIso(values.startAt)
    const messages: Partial<Record<keyof SessionFormValues, string>> = {
      name: nameError(values.name),
      startAt: start === null ? "Nhập giờ bắt đầu" : undefined,
      endAt: endError(start, toVietnamIso(values.endAt)),
    }
    for (const [field, message] of Object.entries(messages)) {
      if (message) context.addIssue({ code: "custom", path: [field], message })
    }
  })

/** Khung giờ đã nhập, đọc lại theo kiểu ngày/tháng/năm; chưa đủ hai ô thì `null`. */
export function sessionPreview({ startAt, endAt }: SessionFormValues): string | null {
  const [start, end] = [toVietnamIso(startAt), toVietnamIso(endAt)]
  return start && end ? sessionWindow(start, end) : null
}

export function sessionFormValues({ name, startAt, endAt }: AdminSession): SessionFormValues {
  return { name, startAt: toVietnamInput(startAt), endAt: toVietnamInput(endAt) }
}

export function hasSessionChanges(values: SessionFormValues, session: AdminSession): boolean {
  const loaded = sessionFormValues(session)
  return values.name.trim() !== loaded.name || values.startAt !== loaded.startAt || values.endAt !== loaded.endAt
}

/** Từ biểu mẫu đã kiểm. Giờ không đổi thì gửi lại đúng giờ của máy chủ: ô chỉ có tới phút. */
export function toSessionDraft(values: SessionFormValues, session: AdminSession | null): SessionDraft {
  const time = (field: "startAt" | "endAt") => {
    if (session && toVietnamInput(session[field]) === values[field]) return session[field]
    const iso = toVietnamIso(values[field])
    if (iso === null) throw new Error("Biểu mẫu phiên chưa được kiểm")
    return iso
  }
  return { name: values.name.trim(), startAt: time("startAt"), endAt: time("endAt") }
}
