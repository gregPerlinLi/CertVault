/** Whether the About dialog is open; it is reached from the account menu and the sidebar */
export const useAbout = createGlobalState(() => ({ visible: ref(false) }));
