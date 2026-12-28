import { NoticeAlert, type NoticeAlertProps, type PageNotice } from "@/components/NoticeAlert"

export interface DishNotice extends Omit<PageNotice, "subject"> {
  /** Nói rõ món nào khi đang ở danh sách. */
  dishName?: string
}

export interface DishNoticeAlertProps extends Omit<NoticeAlertProps, "notice"> {
  notice: DishNotice
}

/** Câu báo ở đầu trang của khu món ăn. */
export function DishNoticeAlert({ notice: { dishName, ...notice }, ...props }: DishNoticeAlertProps) {
  return <NoticeAlert notice={{ ...notice, subject: dishName }} {...props} />
}
