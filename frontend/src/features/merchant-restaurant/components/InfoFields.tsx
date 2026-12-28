import { useController, useFormContext } from "react-hook-form"
import { FormField } from "@/components/FormField"
import { MoneyField } from "@/components/MoneyField"
import { CuisineField, type CuisineFieldProps } from "@/features/merchant-restaurant/components/CuisineField"
import type { InfoValues } from "@/features/merchant-restaurant/profileForm"

// Các ô dùng chung cho khai hồ sơ và sửa thông tin; đặt trong `FormProvider` của biểu mẫu.

export const INFO_FIELDS = ["name", "phone", "deliveryFee", "street", "ward", "province", "cuisineIds"] as const satisfies ReadonlyArray<keyof InfoValues>

export function InfoFields() {
  const {
    register,
    formState: { errors },
  } = useFormContext<InfoValues>()
  const { ref: feeRef, ...fee } = useController<InfoValues, "deliveryFee">({ name: "deliveryFee" }).field
  return (
    <div className="grid grid-cols-2 items-start gap-4">
      <FormField
        id="quan-name"
        label="Tên quán"
        autoComplete="off"
        wrapperClassName="col-span-2"
        error={errors.name?.message}
        {...register("name")}
      />
      <FormField id="quan-phone" label="Số điện thoại" type="tel" autoComplete="off" error={errors.phone?.message} {...register("phone")} />
      <MoneyField
        id="quan-deliveryFee"
        label="Phí giao (đồng)"
        placeholder="Ví dụ 15.000"
        error={errors.deliveryFee?.message}
        value={fee.value}
        onValueChange={fee.onChange}
        onBlur={fee.onBlur}
        ref={feeRef}
      />
      <FormField
        id="quan-street"
        label="Địa chỉ (số nhà, đường)"
        autoComplete="off"
        wrapperClassName="col-span-2"
        error={errors.street?.message}
        {...register("street")}
      />
      <FormField id="quan-ward" label="Phường / Xã" autoComplete="off" error={errors.ward?.message} {...register("ward")} />
      <FormField id="quan-province" label="Tỉnh / Thành phố" autoComplete="off" error={errors.province?.message} {...register("province")} />
    </div>
  )
}

export function CuisineInput(props: Pick<CuisineFieldProps, "current" | "labelledBy">) {
  const {
    field: { ref, value, onChange },
    fieldState,
  } = useController<InfoValues, "cuisineIds">({ name: "cuisineIds" })
  return <CuisineField {...props} ref={ref} value={value} onChange={onChange} error={fieldState.error?.message} />
}
