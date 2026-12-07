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
  const systemDark = usePreferredDark();

  const preference = computed<ThemeMode>({
    get: () => mode.store.value as ThemeMode,
    set: (v) => (mode.value = v)
  });
  const isDark = computed(() => mode.state.value === "dark");

  /**
   * Change the theme preference. When the resolved colours actually change,
   * reveal the new theme as a circle growing from the clicked element.
   */
  const setPreference = (next: ThemeMode, origin?: EventTarget | null) => {
    const willBeDark = next === "auto" ? systemDark.value : next === "dark";
    const canAnimate =
      willBeDark !== isDark.value &&
      typeof document.startViewTransition === "function" &&
      !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (!canAnimate) {
      preference.value = next;
      return;
    }

    const rect = (origin as Element | null)?.getBoundingClientRect?.();
    const x = rect ? rect.left + rect.width / 2 : window.innerWidth / 2;
    const y = rect ? rect.top + rect.height / 2 : 0;
    const radius = Math.hypot(
      Math.max(x, window.innerWidth - x),
      Math.max(y, window.innerHeight - y)
    );

    const transition = document.startViewTransition(async () => {
      preference.value = next;
      await nextTick();
    });
    transition.ready.then(() =>
      document.documentElement.animate(
        {
          clipPath: [
            `circle(0px at ${x}px ${y}px)`,
            `circle(${radius}px at ${x}px ${y}px)`
          ]
        },
        {
          duration: 520,
          easing: "cubic-bezier(0.22, 1, 0.36, 1)",
          pseudoElement: "::view-transition-new(root)"
        }
      )
    );
  };

  return { preference, isDark, setPreference };
});
