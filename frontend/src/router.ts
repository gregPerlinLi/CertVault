import { useToast } from "primevue/usetoast";
import type { RouteLocationNormalized } from "vue-router";
import { createRouter, createWebHistory } from "vue-router";

// Sync views
import NotFound from "@views/NotFound.vue";
import { UserRole } from "@/stores/user";
import type { MessageKey } from "@/composables/i18n";

// Create router
const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: "/",
      component: () => import("@views/SignIn.vue"),
      meta: { title: "auth.signIn" }
    },
    {
      // Where the OAuth server sends the browser to ask the user
      path: "/oauth/consent",
      component: () => import("@views/oauth/Consent.vue"),
      meta: { title: "oauth.pageTitle" }
    },
    {
      path: "/device",
      component: () => import("@views/oauth/Device.vue"),
      meta: { title: "oauth.device.title" }
    },
    {
      path: "/dashboard",
      component: () => import("@views/Dashboard.vue"),
      children: [
        {
          path: "",
          component: () => import("@views/dashboard/Index.vue"),
          meta: { title: "nav.dashboard" }
        },
        {
          path: "account/profile",
          component: () => import("@/views/dashboard/account/Profile.vue"),
          meta: { title: "nav.profile" }
        },
        {
          path: "account/security",
          component: () => import("@/views/dashboard/account/Security.vue"),
          meta: { title: "nav.security" }
        },
        {
          path: "account/integrations",
          component: () => import("@/views/dashboard/account/Integrations.vue"),
          meta: { title: "nav.integrations" }
        },
        {
          path: "users",
          component: () => import("@views/dashboard/Users.vue"),
          meta: { title: "nav.users", minRole: UserRole.Admin }
        },
        {
          path: "groups",
          component: () => import("@views/dashboard/Groups.vue"),
          meta: { title: "nav.groups", minRole: UserRole.Superadmin }
        },
        {
          path: "certificates/ca",
          component: () => import("@views/dashboard/certificates/CA.vue"),
          meta: { title: "nav.caCerts" }
        },
        {
          path: "certificates/ssl",
          component: () => import("@views/dashboard/certificates/SSL.vue"),
          meta: { title: "nav.sslCerts" }
        },
        {
          path: "binding",
          component: () => import("@views/dashboard/Binding.vue"),
          meta: { title: "nav.binding", minRole: UserRole.Admin }
        },
        {
          path: "cross-signing",
          component: () => import("@views/dashboard/CrossSigning.vue"),
          meta: { title: "nav.cross", minRole: UserRole.Admin }
        },
        {
          path: "tools",
          component: () => import("@views/dashboard/Tools.vue"),
          meta: { title: "nav.tools" }
        },
        {
          path: "sessions",
          component: () => import("@views/dashboard/Sessions.vue"),
          meta: { title: "nav.sessions", minRole: UserRole.Superadmin }
        },
        {
          // One-time private key link handed out by an AI client (MCP)
          path: "privkey/:ticket",
          component: () => import("@views/dashboard/PrivkeyLink.vue"),
          meta: { title: "nav.privkeyLink" }
        },
        {
          // Private key exports the CLI asked for; ?request= opens one
          path: "cli-requests",
          component: () => import("@views/dashboard/CliRequests.vue"),
          meta: { title: "nav.cliRequests" }
        },
        {
          path: "messages",
          component: () => import("@views/dashboard/Messages.vue"),
          meta: { title: "nav.messages" }
        },
        {
          path: "audit",
          component: () => import("@views/dashboard/Audit.vue"),
          meta: { title: "nav.audit", minRole: UserRole.Superadmin }
        },
        {
          path: "settings",
          component: () => import("@views/dashboard/Settings.vue"),
          meta: { title: "nav.settings", minRole: UserRole.Superadmin }
        }
      ]
    },
    {
      path: "/:pathMatch(.*)*",
      component: NotFound,
      meta: { title: "notFound.title" }
    }
  ]
});

const AFTER_SIGN_IN = "certvault-after-sign-in";
/** Only these pages of this app are returned to after signing in: private key links, CLI and OAuth requests */
const safeRedirect = (value: unknown) =>
  typeof value === "string" &&
  /^\/(dashboard\/privkey\/[\w-]+|dashboard\/cli-requests(\?request=[\w-]+)?|oauth\/consent\?state=[\w-]+|device(\?user_code=[\w-]+)?)$/.test(
    value
  )
    ? value
    : undefined;
/** The page to come back to; of a consent page's parameters only the ticket matters */
const returnTarget = (to: RouteLocationNormalized) =>
  safeRedirect(
    to.path === "/oauth/consent"
      ? `${to.path}?state=${String(to.query.state ?? "")}`
      : to.fullPath
  );
/** Where to go once signed in: the page that asked for it, else the dashboard */
export const afterSignIn = (query?: unknown) => {
  const target =
    safeRedirect(query) ?? safeRedirect(sessionStorage.getItem(AFTER_SIGN_IN));
  sessionStorage.removeItem(AFTER_SIGN_IN);
  return target ?? "/dashboard";
};

// Set guards
router.beforeEach(async (to) => {
  /* Services */
  const toast = (() => {
    try {
      const toast = useToast();
      return toast;
    } catch {
      return undefined;
    }
  })();

  /* Stores */
  const common = useCommonStore();
  const user = useUserStore();

  // An invalid OAuth request is explained without signing in
  const oauthError = to.path === "/oauth/consent" && !!to.query.error;

  // Initialize
  // These links are often opened signed out: it just leads to the sign-in page
  await common.initialize(
    to.path === "/" || oauthError || returnTarget(to) ? undefined : toast
  );

  // Redirect
  if (to.path === "/" && user.isSignedIn.value) {
    return afterSignIn(to.query.redirect);
  }
  if (oauthError) {
    return;
  }
  if (to.path !== "/" && !user.isSignedIn.value) {
    // Come back to it after signing in (kept for the OIDC round trip too)
    const target = returnTarget(to);
    if (target) {
      sessionStorage.setItem(AFTER_SIGN_IN, target);
      return { path: "/", query: { redirect: target } };
    }
    return "/";
  }
  const minRole = to.meta.minRole as UserRole | undefined;
  if (minRole !== undefined && (user.role.value ?? 0) < minRole) {
    return "/dashboard";
  }
});

// Localized document title
const { t, locale } = useI18n();
const { name: appName } = useBranding();
const currentTitleKey = ref<MessageKey | null>(null);
router.afterEach((to) => {
  currentTitleKey.value = (to.meta.title as MessageKey | undefined) ?? null;
});
watchEffect(() => {
  void locale.value;
  document.title =
    currentTitleKey.value === null
      ? appName.value
      : `${t(currentTitleKey.value)} · ${appName.value}`;
});

// Export router
export default router;
