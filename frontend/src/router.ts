import { useToast } from "primevue/usetoast";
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
          path: "users",
          component: () => import("@views/dashboard/Users.vue"),
          meta: { title: "nav.users", minRole: UserRole.Admin }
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
          path: "audit",
          component: () => import("@views/dashboard/Audit.vue"),
          meta: { title: "nav.audit", minRole: UserRole.Superadmin }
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

  // Initialize
  await common.initialize(to.path === "/" ? undefined : toast);

  // Redirect
  if (to.path === "/" && user.isSignedIn.value) {
    return "/dashboard";
  }
  if (to.path !== "/" && !user.isSignedIn.value) {
    return "/";
  }
  const minRole = to.meta.minRole as UserRole | undefined;
  if (minRole !== undefined && (user.role.value ?? 0) < minRole) {
    return "/dashboard";
  }
});

// Localized document title
const { t, locale } = useI18n();
const currentTitleKey = ref<MessageKey | null>(null);
router.afterEach((to) => {
  currentTitleKey.value = (to.meta.title as MessageKey | undefined) ?? null;
});
watchEffect(() => {
  void locale.value;
  document.title =
    currentTitleKey.value === null
      ? "CertVault"
      : `${t(currentTitleKey.value)} · CertVault`;
});

// Export router
export default router;
