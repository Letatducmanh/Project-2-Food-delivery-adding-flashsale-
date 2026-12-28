import { useEffect, useEffectEvent, useRef, useState } from "react"
import type { FieldValues, Path, UseFormReturn } from "react-hook-form"
import type { PageNotice } from "@/components/NoticeAlert"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"

/** Gọi `focus` sau khi lần vẽ kế tiếp xong: ô và nút đang khóa thì không nhận con trỏ. */
export function useFocusAfterUnlock(focus: () => void): () => void {
  const [count, setCount] = useState(0)
  const onUnlock = useEffectEvent(focus)
  useEffect(() => {
    if (count > 0) onUnlock()
  }, [count])
  return () => setCount((current) => current + 1)
}

/** Kết quả gửi của một biểu mẫu hồ sơ: lỗi theo ô vào đúng ô, lỗi khác thành câu báo; con trỏ tới chỗ cần xem. */
export function useFormOutcome<Values extends FieldValues, Checked>(
  form: UseFormReturn<Values, unknown, Checked>,
  /** Theo thứ tự trên trang. */
  fields: ReadonlyArray<Path<Values>>
) {
  const [notice, setNotice] = useState<PageNotice | null>(null)
  const noticeRef = useRef<HTMLDivElement>(null)
  const focusLater = useFocusAfterUnlock(() => {
    const field = fields.find((name) => form.getFieldState(name).error)
    if (field) form.setFocus(field)
    else noticeRef.current?.focus()
  })

  function showNotice(text: string) {
    setNotice({ tone: "error", text })
    focusLater()
  }

  return {
    notice,
    noticeRef,
    showNotice,
    clear: () => setNotice(null),
    /** Kiểm tại chỗ không đạt: thư viện đưa con trỏ theo thứ tự đăng ký ô, không theo thứ tự trên trang. */
    focusError: focusLater,
    showError(error: ApiError) {
      const text = commerceErrorMessage(error, "merchantProfile")
      const wrong = fields.filter((name) => error.fieldErrors[name])
      if (wrong.length === 0) {
        showNotice(text)
        return
      }
      for (const name of wrong) {
        form.setError(name, { type: "server", message: error.code === "VALIDATION_ERROR" ? error.fieldErrors[name] : text })
      }
      focusLater()
    },
  }
}
