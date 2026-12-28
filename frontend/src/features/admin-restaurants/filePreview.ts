// Tệp do chủ quán tải lên. Trang chỉ hiện ba kiểu máy chủ nhận; kiểu khác thì chỉ cho tải xuống.

const PREVIEW_KINDS: Record<string, "pdf" | "image"> = {
  "application/pdf": "pdf",
  "image/jpeg": "image",
  "image/png": "image",
}

export function previewKind(contentType: string): "pdf" | "image" | null {
  return PREVIEW_KINDS[contentType] ?? null
}

/** Đặt lại kiểu theo giấy: địa chỉ `blob:` cùng nguồn với trang nên không để trình duyệt mở tệp như HTML. */
export function safeBlob(raw: Blob, contentType: string): Blob {
  return new Blob([raw], { type: previewKind(contentType) ? contentType : "application/octet-stream" })
}
