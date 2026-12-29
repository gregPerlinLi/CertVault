import { definePreset } from "@primeuix/themes";
import Aura from "@primeuix/themes/aura";

// Shield blue ramp from the logo, and a navy-tinted "night sky" surface ramp
export const CertVaultPreset = definePreset(Aura, {
  primitive: {
    borderRadius: {
      none: "0",
      xs: "4px",
      sm: "8px",
      md: "12px",
      lg: "16px",
      xl: "24px"
    }
  },
  semantic: {
    primary: {
      50: "#eef4fe",
      100: "#d9e6fd",
      200: "#b5cefb",
      300: "#84aff8",
      400: "#4285f4",
      500: "#2879ea",
      600: "#1a62d1",
      700: "#164fa8",
      800: "#153f84",
      900: "#14356b",
      950: "#0b2a5c"
    },
    transitionDuration: "0.18s",
    focusRing: {
      width: "2px",
      style: "solid",
      color: "{primary.color}",
      offset: "2px",
      shadow: "none"
    },
    formField: {
      paddingX: "0.875rem",
      paddingY: "0.5625rem",
      sm: { fontSize: "0.875rem", paddingX: "0.75rem", paddingY: "0.4375rem" },
      borderRadius: "{border.radius.md}"
    },
    list: {
      padding: "0.375rem",
      gap: "2px",
      option: { padding: "0.5rem 0.75rem", borderRadius: "{border.radius.sm}" }
    },
    navigation: {
      item: { borderRadius: "{border.radius.sm}" }
    },
    overlay: {
      select: {
        borderRadius: "{border.radius.lg}",
        shadow: "0 18px 40px -12px rgba(3, 8, 24, 0.45)"
      },
      popover: {
        borderRadius: "{border.radius.lg}",
        shadow: "0 18px 40px -12px rgba(3, 8, 24, 0.45)"
      },
      modal: {
        borderRadius: "28px",
        padding: "1.5rem",
        shadow: "0 40px 80px -24px rgba(3, 8, 24, 0.55)"
      }
    },
    colorScheme: {
      light: {
        surface: {
          0: "#ffffff",
          50: "#f5f7fc",
          100: "#e9edf6",
          200: "#d3dae9",
          300: "#b0bbd3",
          400: "#8592b0",
          500: "#5f6c8c",
          600: "#46526f",
          700: "#323c56",
          800: "#212a40",
          900: "#151c2f",
          950: "#0b1020"
        },
        primary: {
          color: "{primary.600}",
          contrastColor: "#ffffff",
          hoverColor: "{primary.700}",
          activeColor: "{primary.800}"
        },
        highlight: {
          background: "color-mix(in srgb, {primary.500}, transparent 86%)",
          focusBackground: "color-mix(in srgb, {primary.500}, transparent 78%)",
          color: "{primary.800}",
          focusColor: "{primary.900}"
        },
        mask: { background: "rgba(21, 28, 47, 0.28)", color: "{surface.200}" },
        formField: {
          background: "rgba(255, 255, 255, 0.72)",
          disabledBackground: "rgba(211, 218, 233, 0.5)",
          borderColor: "rgba(70, 82, 111, 0.22)",
          hoverBorderColor: "rgba(70, 82, 111, 0.4)",
          color: "{surface.800}",
          placeholderColor: "{surface.500}",
          iconColor: "{surface.500}"
        },
        text: {
          color: "{surface.800}",
          hoverColor: "{surface.900}",
          mutedColor: "{surface.600}",
          hoverMutedColor: "{surface.700}"
        },
        content: {
          background: "rgba(255, 255, 255, 0.55)",
          hoverBackground: "rgba(26, 98, 209, 0.06)",
          borderColor: "rgba(70, 82, 111, 0.14)",
          color: "{text.color}",
          hoverColor: "{text.hover.color}"
        },
        overlay: {
          select: {
            background: "rgba(250, 251, 255, 0.92)",
            borderColor: "rgba(70, 82, 111, 0.16)",
            color: "{text.color}"
          },
          popover: {
            background: "rgba(250, 251, 255, 0.92)",
            borderColor: "rgba(70, 82, 111, 0.16)",
            color: "{text.color}"
          },
          modal: {
            background: "rgba(248, 250, 255, 0.86)",
            borderColor: "rgba(255, 255, 255, 0.9)",
            color: "{text.color}"
          }
        },
        list: {
          option: { focusBackground: "rgba(26, 98, 209, 0.08)" }
        },
        navigation: {
          item: {
            focusBackground: "rgba(26, 98, 209, 0.08)",
            activeBackground: "rgba(26, 98, 209, 0.1)"
          }
        }
      },
      dark: {
        surface: {
          0: "#ffffff",
          50: "#f4f6fb",
          100: "#e6eaf3",
          200: "#c9d1e3",
          300: "#a8b3cc",
          400: "#8592b0",
          500: "#5f6c8c",
          600: "#434f6c",
          700: "#2f3a55",
          800: "#1f2840",
          900: "#141b2e",
          950: "#0b1020"
        },
        primary: {
          color: "{primary.400}",
          contrastColor: "#06122b",
          hoverColor: "{primary.300}",
          activeColor: "{primary.200}"
        },
        highlight: {
          background: "color-mix(in srgb, {primary.400}, transparent 82%)",
          focusBackground: "color-mix(in srgb, {primary.400}, transparent 72%)",
          color: "{surface.0}",
          focusColor: "{surface.0}"
        },
        mask: { background: "rgba(3, 6, 16, 0.55)", color: "{surface.200}" },
        formField: {
          background: "rgba(8, 12, 26, 0.55)",
          disabledBackground: "rgba(47, 58, 85, 0.45)",
          borderColor: "rgba(168, 179, 204, 0.2)",
          hoverBorderColor: "rgba(168, 179, 204, 0.36)",
          color: "{surface.50}",
          placeholderColor: "{surface.400}",
          iconColor: "{surface.300}"
        },
        text: {
          color: "{surface.50}",
          hoverColor: "{surface.0}",
          mutedColor: "{surface.300}",
          hoverMutedColor: "{surface.200}"
        },
        content: {
          background: "rgba(20, 27, 46, 0.5)",
          hoverBackground: "rgba(66, 133, 244, 0.08)",
          borderColor: "rgba(168, 179, 204, 0.12)",
          color: "{text.color}",
          hoverColor: "{text.hover.color}"
        },
        overlay: {
          select: {
            background: "rgba(18, 24, 42, 0.94)",
            borderColor: "rgba(168, 179, 204, 0.16)",
            color: "{text.color}"
          },
          popover: {
            background: "rgba(18, 24, 42, 0.94)",
            borderColor: "rgba(168, 179, 204, 0.16)",
            color: "{text.color}"
          },
          modal: {
            background: "rgba(17, 23, 41, 0.84)",
            borderColor: "rgba(168, 179, 204, 0.16)",
            color: "{text.color}"
          }
        },
        list: {
          option: { focusBackground: "rgba(66, 133, 244, 0.12)" }
        },
        navigation: {
          item: {
            focusBackground: "rgba(66, 133, 244, 0.12)",
            activeBackground: "rgba(66, 133, 244, 0.16)"
          }
        }
      }
    }
  },
  components: {
    datatable: {
      header: { background: "transparent", borderColor: "transparent" },
      headerCell: {
        background: "transparent",
        color: "{text.muted.color}"
      },
      row: { background: "transparent" },
      footer: { background: "transparent" },
      bodyCell: { borderColor: "{content.border.color}" }
    },
    paginator: {
      root: { background: "transparent" }
    },
    button: {
      root: { label: { fontWeight: "600" } }
    },
    // These float over other content, so the see-through content background is not enough
    datepicker: {
      panel: {
        background: "{overlay.popover.background}",
        borderColor: "{overlay.popover.border.color}"
      },
      header: { background: "transparent" }
    },
    menu: {
      root: {
        background: "{overlay.popover.background}",
        borderColor: "{overlay.popover.border.color}"
      }
    },
    dialog: {
      title: { fontSize: "1.125rem", fontWeight: "650" }
    },
    tooltip: {
      root: { borderRadius: "10px", padding: "0.375rem 0.625rem" }
    },
    tag: {
      root: {
        fontSize: "0.75rem",
        fontWeight: "600",
        padding: "0.2rem 0.55rem"
      }
    }
  }
});
