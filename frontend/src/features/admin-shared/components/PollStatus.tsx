import type { QueueList } from "@/features/admin-shared/hooks/useQueueList"

/** Dòng nhỏ khi lần hỏi lại vừa rồi bị lỗi mà trang vẫn còn dữ liệu cũ. */
export function PollStatus({ list }: { list: Pick<QueueList<unknown>, "isError" | "page"> }) {
  return (
    <p role="status" className="text-sm leading-5 text-foreground-muted">
      {list.isError && list.page !== undefined ? "Chưa cập nhật được danh sách, sẽ tự thử lại." : null}
    </p>
  )
}
