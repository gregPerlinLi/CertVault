export type ThemeMode = "auto" | "light" | "dark";

export const useTheme = createGlobalState(() => {
  const mode = useColorMode({
    selector: "html",
    attribute: "class",
    modes: { dark: "app-dark", light: "app-light" },
    storageKey: "certvault-theme",
    initialValue: "auto",
    disableTransition: true
  });

  const preference = computed<ThemeMode>({
    get: () => mode.store.value as ThemeMode,
    set: (v) => (mode.value = v)
  });
  const isDark = computed(() => mode.state.value === "dark");

  return { preference, isDark };
});
