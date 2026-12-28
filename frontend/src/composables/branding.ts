import { getBranding } from "@api/authentication/branding";

export const DEFAULT_NAME = "CertVault";
export const DEFAULT_LOGO = "/favicon.svg";

/** Name and logo of this installation. Remembered, so that index.html can already show them while loading */
export const useBranding = createGlobalState(() => {
  /* States */
  const stored = useStorage("certvault-branding", { name: "", logo: "" });

  /* Getters */
  const name = computed(() => stored.value.name || DEFAULT_NAME);
  const logo = computed(() => stored.value.logo || DEFAULT_LOGO);
  const isCustom = computed(
    () => name.value !== DEFAULT_NAME || logo.value !== DEFAULT_LOGO
  );

  /* Actions */
  const load = async () => {
    try {
      const b = await getBranding({ abort: { timeout: 5000 } });
      stored.value = { name: b.name, logo: b.logo };
    } catch {
      // The remembered or built-in ones are shown
    }
  };

  /* Watches */
  watchEffect(() => {
    const icon = document.querySelector<HTMLLinkElement>("link[rel=icon]");
    if (icon && icon.getAttribute("href") !== logo.value) {
      icon.removeAttribute("type");
      icon.href = logo.value;
    }
  });

  return { name, logo, isCustom, load };
});
