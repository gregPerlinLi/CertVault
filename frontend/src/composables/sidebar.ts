/** Desktop sidebar: pinned beside the page, or a rail of icons that opens over it. Remembered per browser. */
export const useSidebar = createGlobalState(() => {
  const mode = useStorage<"pinned" | "floating">("certvault-sidebar", "pinned");
  const pinned = computed(() => mode.value !== "floating");
  const toggle = () => (mode.value = pinned.value ? "floating" : "pinned");

  return { pinned, toggle };
});
