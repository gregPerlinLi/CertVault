const isMac = /mac|iphone|ipad/i.test(navigator.platform);

/** The command palette: opened from the header or with Ctrl+K (⌘K on a Mac) */
export const useCommandPalette = createGlobalState(() => {
  const visible = ref(false);
  /** Counts certificates issued, renewed or imported from the palette, so the page behind it can reload */
  const changes = ref(0);

  const matchesShortcut = (ev: KeyboardEvent) =>
    (isMac ? ev.metaKey && !ev.ctrlKey : ev.ctrlKey && !ev.metaKey) &&
    !ev.altKey &&
    !ev.shiftKey &&
    ev.key.toLowerCase() === "k";

  return {
    visible,
    changes,
    matchesShortcut,
    shortcut: isMac ? "⌘K" : "Ctrl K"
  };
});
