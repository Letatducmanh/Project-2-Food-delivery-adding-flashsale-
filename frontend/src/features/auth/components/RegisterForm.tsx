import { zodResolver } from "@hookform/resolvers/zod"
import { CircleAlert } from "lucide-react"
import { useState } from "react"
import { useForm } from "react-hook-form"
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

  const form = useForm<RegisterInput>({
    resolver: zodResolver(registerSchema),
    mode: "onTouched",
    defaultValues: { fullName: "", email: "", phone: "", password: "" },
  })
  const { register, handleSubmit, formState } = form
  const { errors, isSubmitting } = formState

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null)
    setTraceId(undefined)
    try {
      const { email } = await submit(values)
      navigate("/dang-nhap", { state: { registered: { email } } })
    } catch (error) {
      const applied = applyServerError(normalizeAxiosError(error), form, FIELDS)
      setFormError(applied.formError)
      setTraceId(applied.traceId)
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
        label="Họ và tên"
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
        hint="8–64 ký tự, không dấu cách, có ít nhất một chữ cái và một chữ số"
        error={errors.password?.message}
        {...register("password")}
      />
      <Button type="submit" size="lg" className="mt-2 w-full" loading={isSubmitting}>
        Đăng ký
      </Button>
    </form>
  )
}
