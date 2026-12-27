import { CircleAlert, Info } from "lucide-react"
import { Alert, AlertDescription } from "@/components/ui/alert"
import type { ActionNotice } from "@/features/merchant-orders/actionNotice"

/** Kết quả không như ý của một thao tác đổi trạng thái. `orderCode`: nói rõ đơn nào khi đang ở danh sách. */
export function ActionNoticeAlert({ notice, orderCode, className }: { notice: ActionNotice; orderCode?: string; className?: string }) {
  const Icon = notice.tone === "info" ? Info : CircleAlert
  return (
    <Alert variant={notice.tone === "info" ? "default" : "destructive"} className={className}>
      <Icon aria-hidden="true" />
      <AlertDescription>
        {orderCode ? <span className="font-semibold">{orderCode}: </span> : null}
        {notice.text}
      </AlertDescription>
    </Alert>
  )
}
