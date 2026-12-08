/** Ghi chú món tối đa 200 ký tự (cart-api.md); đếm theo điểm mã như server, không theo đơn vị UTF-16. */
export const NOTE_MAX = 200

export function noteLength(text: string): number {
  return [...text].length
}
