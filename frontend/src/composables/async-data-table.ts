import ErrorPlaceholer from "@comps/placeholder/ErrorPlaceholer.vue";
import LoadingPlaceholder from "@comps/placeholder/LoadingPlaceholder.vue";

export const useAsyncDataTable = () => {
  const { error } = useNotify();
  const { t } = useI18n();

  return defineAsyncComponent({
    suspensible: false,
    loader: () => import("primevue/datatable"),
    loadingComponent: LoadingPlaceholder,
    errorComponent: ErrorPlaceholer,
    onError: (err, retry, fail, attampts) => {
      if (attampts < 5) {
        retry();
      } else {
        error(err.message, t("common.loadComponentFailed"));
        fail();
      }
    }
  });
};
