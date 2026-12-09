// Lazy table sorting, falling back to a default order when no column is sorted
export const useTableSort = <T extends string>(fallback: {
  orderBy: T;
  isAsc: boolean;
}) => {
  const sortField = ref<string>();
  const sortOrder = ref<number>();

  const sortParams = computed(() =>
    sortField.value && sortOrder.value
      ? { orderBy: sortField.value as T, isAsc: sortOrder.value === 1 }
      : fallback
  );

  return { sortField, sortOrder, sortParams };
};
