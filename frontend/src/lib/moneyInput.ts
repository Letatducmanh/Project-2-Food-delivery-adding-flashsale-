import { formatInteger } from "@/lib/format"

// Đọc và định dạng số tiền người dùng gõ. Hàm thuần.

export type MoneyInput = { ok: true; amount: number } | { ok: false; reason: "empty" | "format" | "too-long" }

export const MONEY_FORMAT_MESSAGE = "Nhập số nguyên, ví dụ 39.000"

const MAX_DIGITS = 9
/** Chỉ chữ số, hoặc dấu chấm ngăn đúng nhóm ba chữ số. */
const PLAIN = /^\d+$/
const GROUPED = /^[1-9]\d{0,2}(\.\d{3})+$/

/**
 * "39000" và "39.000" là 39000 đồng. Dấu chấm đặt sai nhóm ("39.5") là sai dạng: bỏ hết dấu chấm thì thành 395 đồng mà
 * người gõ không biết.
 */
export function parseMoneyInput(raw: string): MoneyInput {
  const text = raw.trim()
  if (text === "") return { ok: false, reason: "empty" }
  if (!PLAIN.test(text) && !GROUPED.test(text)) return { ok: false, reason: "format" }
  const digits = text.replaceAll(".", "").replace(/^0+(?=\d)/, "")
  return digits.length > MAX_DIGITS ? { ok: false, reason: "too-long" } : { ok: true, amount: Number(digits) }
}

/** "39000" → "39.000"; chưa hợp lệ thì giữ nguyên để người dùng sửa. */
export function formatMoneyInput(raw: string): string {
  const money = parseMoneyInput(raw)
  return money.ok ? formatInteger(money.amount) : raw
}
