import type { QueueList } from "@/features/admin-shared/hooks/useQueueList"

/** Danh sách không tự hỏi lại: lần tải lại vừa rồi lỗi thì phải có nút để tải. */
export function RefreshFailed({ list }: { list: QueueList<unknown> }) {
  if (!list.isError || list.page === undefined) return null
  return (
    <p role="status" className="text-sm leading-5 text-foreground-muted">
      Chưa cập nhật được danh sách.{" "}
      <button type="button" onClick={list.retry} className="font-semibold text-action underline-offset-4 hover:text-action-hover hover:underline">
        Tải lại
      </button>
    </p>
  )
}
