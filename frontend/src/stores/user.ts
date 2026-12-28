import type { UserProfileDTO } from "@api/types";

// Types
export enum UserRole {
  User = 1,
  Admin = 2,
  Superadmin = 3
}

// Export store
export const useUserStore = createGlobalState(() => {
  /* States */
  const username = ref<string | null>(null);
  const displayName = ref<string | null>(null);
  const email = ref<string | null>(null);
  const isEmailConfirmed = ref<boolean | null>(null);
  const role = ref<UserRole | null>(null);
  const isPasswdInit = ref<boolean | null>(null);

  /* Getters */
  const { t } = useI18n();
  const roleName = (r: UserRole | null | undefined) => {
    switch (r) {
      case UserRole.User:
        return t("role.user");
      case UserRole.Admin:
        return t("role.admin");
      case UserRole.Superadmin:
        return t("role.superadmin");
      default:
        return null;
    }
  };
  const displayRole = computed(() => roleName(role.value));
  const isUser = computed(() => role.value === UserRole.User);
  const isAdmin = computed(() => role.value === UserRole.Admin);
  const isSuperadmin = computed(() => role.value === UserRole.Superadmin);
  const isSignedIn = computed(() => username.value !== null);
  const getRoleClass = computed(() => (r?: UserRole) => {
    switch (r ?? role.value) {
      case UserRole.Admin:
        return "role-2";
      case UserRole.Superadmin:
        return "role-3";
      default:
        return null;
    }
  });

  /* Actions */
  const clear = () => {
    username.value = null;
    displayName.value = null;
    email.value = null;
    role.value = null;
  };
  const update = (dto: UserProfileDTO) => {
    username.value = dto.username;
    displayName.value = dto.displayName;
    email.value = dto.email;
    isEmailConfirmed.value = dto.emailConfirmed;
    role.value = dto.role;
    isPasswdInit.value = dto.isPasswordInitialized;
  };

  // Returns
  return {
    username,
    displayName,
    email,
    isEmailConfirmed,
    role,
    isPasswdInit,

    displayRole,
    isUser,
    isAdmin,
    isSuperadmin,
    isSignedIn,
    getRoleClass,
    roleName,

    clear,
    update
  };
});
