import type { ToastMessageOptions } from "primevue/toast";
import { useToast } from "primevue/usetoast";

export const useNotify = () => {
  const toast = useToast();
  const { t } = useI18n();

  const success = (
    detail: string,
    summary: string = t("notify.success"),
    life: number = 2500
  ) => {
    const msg = {
      severity: "success",
      summary,
      detail,
      life
    } satisfies ToastMessageOptions;
    toast.add(msg);
    return msg;
  };
  const info = (
    detail: string,
    summary: string = t("notify.info"),
    life?: number
  ) => {
    const msg = {
      severity: "info",
      summary,
      detail,
      life
    } satisfies ToastMessageOptions;
    toast.add(msg);
    return msg;
  };
  const warn = (
    detail: string,
    summary: string = t("notify.warn"),
    life: number = 4000
  ) => {
    const msg = {
      severity: "warn",
      summary,
      detail,
      life
    } satisfies ToastMessageOptions;
    toast.add(msg);
    return msg;
  };
  const error = (
    detail: string,
    summary: string = t("notify.error"),
    life: number = 5000
  ) => {
    const msg = {
      severity: "error",
      summary,
      detail,
      life
    } satisfies ToastMessageOptions;
    toast.add(msg);
    return msg;
  };
  const secondary = (
    detail: string,
    summary: string = t("notify.info"),
    life: number = 2000
  ) => {
    const msg = {
      severity: "secondary",
      summary,
      detail,
      life
    } satisfies ToastMessageOptions;
    toast.add(msg);
    return msg;
  };
  const contrast = (
    detail: string,
    summary: string = t("notify.info"),
    life: number = 3000
  ) => {
    const msg = {
      severity: "contrast",
      summary,
      detail,
      life
    } satisfies ToastMessageOptions;
    toast.add(msg);
    return msg;
  };
  const remove = (msg: ToastMessageOptions) => toast.remove(msg);
  const removeAll = () => toast.removeAllGroups();

  return { success, info, warn, error, secondary, contrast, remove, removeAll };
};
