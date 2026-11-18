import { zodResolver } from "@hookform/resolvers/zod"
import { CircleAlert } from "lucide-react"
import { useState } from "react"
import { useForm, useWatch } from "react-hook-form"
import { useNavigate } from "react-router"
import { FormField } from "@/components/FormField"
import { PasswordField } from "@/components/PasswordField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { applyServerError } from "@/features/auth/formErrors"
import { useRegister, type RegisterVariant } from "@/features/auth/hooks/useRegister"
import { registerSchema, type RegisterInput } from "@/features/auth/schemas"
import { normalizeAxiosError } from "@/lib/errors"

const FIELDS = ["fullName", "email", "phone", "password"] as const

// Chỉ đổi chữ hiển thị; trường gửi lên máy chủ vẫn là `fullName`.
const FULL_NAME_LABEL: Record<RegisterVariant, string> = { customer: "Họ và tên", partner: "Họ và tên chủ quán" }
// Dấu cách không ngắt giữa "ký" và "tự" (dòng hẹp ở 390px không được tách đôi cụm này).
const PASSWORD_RULE = "8–64 ký tự, không dấu cách, có ít nhất một chữ cái và một chữ số"
// Mật khẩu vừa bị xóa: MỘT dòng gộp lời nhắc và quy tắc (thay gợi ý). Nếu ô đang có lỗi riêng thì chỉ nhắc ngắn, tránh lặp quy tắc.
const CLEARED_NOTE_WITH_RULE = `Vì an toàn, bạn nhập lại mật khẩu (${PASSWORD_RULE}).`
const CLEARED_NOTE_SHORT = "Vì an toàn, bạn nhập lại mật khẩu."

/**
 * Form đăng ký dùng chung cho khách hàng (`customer`) và đối tác (`partner`); khác nhau ở đường gọi API.
 * Lỗi theo ô hiện dưới đúng ô (409 CONFLICT: ô email và/hoặc phone). Lỗi máy chủ theo ô: giữ mọi ô, chỉ xóa mật khẩu.
 * Thành công: KHÔNG đăng nhập thay; chuyển `/dang-nhap` kèm `registered: { email }` trong trạng thái điều hướng
 * (không đưa email lên URL).
 */
export function RegisterForm({ variant }: { variant: RegisterVariant }) {
  const navigate = useNavigate()
  const { submit } = useRegister(variant)
  const [formError, setFormError] = useState<string | null>(null)
  const [traceId, setTraceId] = useState<string | undefined>()
  const [passwordCleared, setPasswordCleared] = useState(false)

  const form = useForm<RegisterInput>({
    resolver: zodResolver(registerSchema),
    mode: "onTouched",
    defaultValues: { fullName: "", email: "", phone: "", password: "" },
  })
  const { register, handleSubmit, formState } = form
  const { errors, isSubmitting } = formState
  const passwordValue = useWatch({ control: form.control, name: "password" })

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null)
    setTraceId(undefined)
    setPasswordCleared(false)
    try {
      const { email } = await submit(values)
      navigate("/dang-nhap", { state: { registered: { email } } })
    } catch (error) {
      const applied = applyServerError(normalizeAxiosError(error), form, FIELDS)
      setFormError(applied.formError)
      setTraceId(applied.traceId)
      setPasswordCleared(applied.passwordCleared)
    }
  })

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
      {formError ? (
        <Alert variant="destructive">
          <CircleAlert aria-hidden="true" />
          <AlertDescription>
            {formError}
            {traceId ? <span className="mt-1 block text-xs leading-4">Mã tham chiếu: {traceId}</span> : null}
          </AlertDescription>
        </Alert>
      ) : null}
      <FormField
        id="register-fullName"
        label={FULL_NAME_LABEL[variant]}
        autoComplete="name"
        placeholder="Nguyễn Văn A"
        error={errors.fullName?.message}
        {...register("fullName")}
      />
      <FormField
        id="register-email"
        label="Email"
        type="email"
        inputMode="email"
        autoComplete="email"
        autoCapitalize="none"
        spellCheck={false}
        placeholder="ten@example.com"
        error={errors.email?.message}
        {...register("email")}
      />
      <FormField
        id="register-phone"
        label="Số điện thoại"
        type="tel"
        inputMode="tel"
        autoComplete="tel"
        placeholder="0901 234 567"
        error={errors.phone?.message}
        {...register("phone")}
      />
      <PasswordField
        id="register-password"
        label="Mật khẩu"
        autoComplete="new-password"
        placeholder="Tạo mật khẩu"
        hint={PASSWORD_RULE}
        error={errors.password?.message}
        note={
          passwordCleared && passwordValue === ""
            ? errors.password
              ? CLEARED_NOTE_SHORT
              : CLEARED_NOTE_WITH_RULE
            : undefined
        }
        {...register("password")}
      />
      <Button type="submit" size="lg" className="mt-2 w-full" loading={isSubmitting}>
        Đăng ký
      </Button>
    </form>
  )
}
