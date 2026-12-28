import { useRef, type ComponentProps } from "react"
import { Button } from "@/components/ui/button"
import { uploadFileError, type UploadRule } from "@/lib/uploadFile"

export interface FileButtonProps extends Omit<ComponentProps<typeof Button>, "type" | "onClick" | "onSelect" | "asChild"> {
  rule: UploadRule
  onSelect: (file: File) => void
  /** Tệp vừa chọn không dùng được; nơi gọi giữ nguyên tệp đã chọn trước đó. */
  onReject: (message: string) => void
}

/** Nút mở cửa sổ chọn một tệp và kiểm nhanh tệp đó. */
export function FileButton({ rule, onSelect, onReject, ...props }: FileButtonProps) {
  const input = useRef<HTMLInputElement>(null)

  function read(files: FileList | null) {
    const file = files?.[0]
    // Cửa sổ chọn tệp bị hủy: không có gì để đổi.
    if (!file) return
    const problem = uploadFileError(rule, file)
    if (problem) onReject(problem)
    else onSelect(file)
  }

  return (
    <>
      <input
        ref={input}
        type="file"
        accept={rule.accept}
        hidden
        onChange={(event) => {
          read(event.target.files)
          // Để chọn lại đúng tệp đó vẫn có sự kiện.
          event.target.value = ""
        }}
      />
      <Button {...props} type="button" onClick={() => input.current?.click()} />
    </>
  )
}
