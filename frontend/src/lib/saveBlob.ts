/** Lưu nội dung đang có trong bộ nhớ thành tệp tải xuống. */
export function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement("a")
  link.href = url
  link.download = fileName
  link.click()
  // Trình duyệt đọc địa chỉ ngay sau lượt bấm, nên lượt sau mới thu hồi.
  setTimeout(() => URL.revokeObjectURL(url), 0)
}
