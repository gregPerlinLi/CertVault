import { createApp } from "vue";

// Vue plugins
import pluginRouter from "@/router";
import pluginPrimeVue from "primevue/config";
import pluginConfirmationService from "primevue/confirmationservice";
import pluginToastService from "primevue/toastservice";

// Vue directive
import directiveTooltip from "primevue/tooltip";
import { vAutoHeight } from "@/utils/auto-height";

// Resources
import { CertVaultPreset } from "@/theme";

// Global stylesheets
import "@/main.css";
import "primeicons/primeicons.css";

// Root component
import App from "@/App.vue";

// Apply theme class before first paint
useTheme();

// Create application
createApp(App)
  .use(pluginRouter)
  .use(pluginPrimeVue, {
    ripple: false,
    theme: {
      preset: CertVaultPreset,
      options: {
        darkModeSelector: ".app-dark",
        cssLayer: {
          name: "primevue",
          order:
            "theme, base, primevue, primevue-overrides, components, utilities"
        }
      }
    }
  })
  .use(pluginConfirmationService)
  .use(pluginToastService)
  .directive("tooltip", directiveTooltip)
  .directive("auto-height", vAutoHeight)
  .mount("#app");

// The loading screen of index.html leaves once the first page can be shown, or failed to load
pluginRouter
  .isReady()
  .catch(() => undefined)
  .finally(() => {
    const splash = document.getElementById("splash");
    splash?.setAttribute("data-done", "");
    setTimeout(() => splash?.remove(), 400);
  });
