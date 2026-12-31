import type { MessageKey } from "@/composables/i18n";

export interface NavItem {
  to: string;
  label: MessageKey;
  /** PrimeIcons class */
  icon: string;
}
export interface NavGroup {
  label: MessageKey;
  items: NavItem[];
}

/** The pages the signed-in user may open, for the sidebar and the command palette */
export const useNavigation = createGlobalState(() => {
  const { isAdmin, isSuperadmin } = useUserStore();

  const groups = computed<NavGroup[]>(() => {
    const ret: NavGroup[] = [
      {
        label: "nav.overview",
        items: [
          { to: "/dashboard", label: "nav.dashboard", icon: "pi-gauge" },
          { to: "/dashboard/messages", label: "nav.messages", icon: "pi-bell" }
        ]
      },
      {
        label: "nav.certificates",
        items: [
          {
            to: "/dashboard/certificates/ca",
            label: "nav.caCerts",
            icon: "pi-building-columns"
          },
          {
            to: "/dashboard/certificates/ssl",
            label: "nav.sslCerts",
            icon: "pi-verified"
          },
          { to: "/dashboard/tools", label: "nav.tools", icon: "pi-wrench" },
          {
            to: "/dashboard/cli-requests",
            label: "nav.cliRequests",
            icon: "pi-code"
          }
        ]
      }
    ];
    if (isAdmin.value || isSuperadmin.value) {
      const items: NavItem[] = [
        { to: "/dashboard/users", label: "nav.users", icon: "pi-users" },
        ...(isSuperadmin.value
          ? [
              {
                to: "/dashboard/groups",
                label: "nav.groups",
                icon: "pi-sitemap"
              } as const
            ]
          : []),
        { to: "/dashboard/binding", label: "nav.binding", icon: "pi-link" },
        {
          to: "/dashboard/cross-signing",
          label: "nav.cross",
          icon: "pi-arrow-right-arrow-left"
        }
      ];
      if (isSuperadmin.value) {
        items.push(
          {
            to: "/dashboard/sessions",
            label: "nav.sessions",
            icon: "pi-desktop"
          },
          { to: "/dashboard/audit", label: "nav.audit", icon: "pi-history" },
          {
            to: "/dashboard/settings",
            label: "nav.settings",
            icon: "pi-sliders-h"
          }
        );
      }
      ret.push({ label: "nav.administration", items });
    }
    ret.push({
      label: "nav.account",
      items: [
        {
          to: "/dashboard/account/profile",
          label: "nav.profile",
          icon: "pi-user"
        },
        {
          to: "/dashboard/account/security",
          label: "nav.security",
          icon: "pi-shield"
        },
        {
          to: "/dashboard/account/integrations",
          label: "nav.integrations",
          icon: "pi-key"
        }
      ]
    });
    return ret;
  });

  return { groups };
});
