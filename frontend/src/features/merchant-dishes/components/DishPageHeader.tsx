import { ArrowLeft } from "lucide-react"
import { Link } from "react-router"

/** Đầu trang thêm và sửa món. `backTo`: trang danh sách đã rời đi. */
export function DishPageHeader({ title, dishName, backTo }: { title: string; dishName?: string; backTo: string }) {
  return (
    <div className="flex flex-col gap-2">
      <Link
        to={backTo}
        className="inline-flex items-center gap-1.5 self-start text-sm leading-5 text-foreground-muted hover:text-foreground hover:underline"
      >
        <ArrowLeft className="size-4" aria-hidden="true" />
        Quay lại Món ăn
      </Link>
      <h1 className="text-3xl leading-9 font-bold tracking-tight">{title}</h1>
      {dishName ? <p className="text-base leading-6 break-words text-foreground-muted">{dishName}</p> : null}
    </div>
  )
}
