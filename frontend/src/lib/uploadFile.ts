import { formatInteger } from "@/lib/format"

// Kiểm nhanh tệp ngay khi chọn; máy chủ vẫn kiểm theo nội dung thật.

export interface UploadRule {
  /** Giá trị `accept` của ô chọn tệp. */
  accept: string
  maxBytes: number
  wrongType: string
  empty: string
  tooLarge: string
}

const KB = 1024
const MB = 1024 * KB

/** Ảnh món, logo, ảnh bìa. */
export const IMAGE_UPLOAD: UploadRule = {
  accept: "image/jpeg,image/png",
  maxBytes: 5 * MB,
  wrongType: "Chỉ nhận ảnh JPEG hoặc PNG.",
  empty: "Tệp ảnh trống. Chọn ảnh khác.",
  tooLarge: "Ảnh quá lớn. Chọn ảnh tối đa 5 MB.",
}

/** Giấy tờ của quán. */
export const DOCUMENT_UPLOAD: UploadRule = {
  accept: "application/pdf,image/jpeg,image/png",
  maxBytes: 10 * MB,
  wrongType: "Chỉ nhận tệp PDF, JPEG hoặc PNG.",
  empty: "Tệp trống. Chọn tệp khác.",
  tooLarge: "Tệp quá lớn. Chọn tệp tối đa 10 MB.",
}

export function uploadFileError(rule: UploadRule, { type, size }: Pick<File, "type" | "size">): string | undefined {
  if (!rule.accept.split(",").includes(type)) return rule.wrongType
  if (size === 0) return rule.empty
  return size > rule.maxBytes ? rule.tooLarge : undefined
}

/** `340 KB`, `1,2 MB`. */
export function formatFileSize(bytes: number): string {
  const kilobytes = Math.ceil(bytes / KB)
  if (kilobytes < KB) return `${formatInteger(kilobytes)} KB`
  return `${(bytes / MB).toFixed(1).replace(".0", "").replace(".", ",")} MB`
}
