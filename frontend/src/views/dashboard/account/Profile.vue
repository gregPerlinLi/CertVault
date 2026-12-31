<script setup lang="ts">
import type { IdentityProof } from "@api/types";
import { getProfile, updateProfile } from "@api/user/user";

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();
const { canConfirm, ensure } = usePasskeys();

/* Stores */
const {
  username,
  displayName,
  email,
  isEmailConfirmed,
  displayRole,
  getRoleClass,
  isPasswdInit
} = useUserStore();

/* Reactive */
const passwd = reactive({
  old: "",
  new: "",
  oldInvalid: false,
  newInvalid: false,
  busy: false
});

const dialog = reactive({
  editDispName: false,
  editEmail: false
});

/* Computed */
const initials = computed(() =>
  (displayName.value ?? username.value ?? "?").trim().slice(0, 1).toUpperCase()
);

/** An account with only a passkey confirms its first password with it */
const passkeyOnly = computed(
  () => isPasswdInit.value === false && canConfirm.value
);

/* Hooks */
onMounted(ensure);
/** Not part of the session, so it is read here */
const groups = ref<string[]>([]);
onMounted(async () => {
  groups.value = (await getProfile().catch(() => null))?.groups ?? [];
});

/* Action */
const onSubmitNewPassword = async (proof?: IdentityProof) => {
  passwd.oldInvalid =
    !proof && isPasswdInit.value === true && passwd.old.length === 0;
  passwd.newInvalid = passwd.new.length === 0;
  if (passwd.oldInvalid) {
    warn(t("profile.oldRequired"));
    return;
  }
  if (passwd.newInvalid) {
    warn(t("profile.passwordRequired"));
    return;
  }

  passwd.busy = true;
  const msg = info(t("profile.progress"));
  try {
    await updateProfile({
      newPassword: passwd.new,
      ...(proof?.passkey
        ? { passkey: proof.passkey }
        : { oldPassword: passwd.old })
    });
    passwd.old = "";
    passwd.new = "";
    isPasswdInit.value = true;
    success(t("profile.passwordDone"));
  } catch (err: unknown) {
    error((err as Error).message, t("profile.failed"));
  }
  remove(msg);
  passwd.busy = false;
};
</script>

<template>
  <div
    class="gap-4 grid grid-cols-1 max-w-4xl xl:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)]">
    <!-- Identity -->
    <Island class="rise" :title="t('profile.identity')">
      <div class="flex gap-4 items-center mb-5">
        <span class="avatar" aria-hidden="true">{{ initials }}</span>
        <div class="flex flex-col min-w-0">
          <Transition mode="out-in" name="swap">
            <p
              :key="displayName ?? ''"
              class="font-semibold text-ink text-xl tracking-tight truncate">
              {{ displayName }}
            </p>
          </Transition>
          <p
            class="font-semibold text-sm"
            :class="getRoleClass() ?? 'text-ink-muted'">
            {{ displayRole }}
          </p>
        </div>
      </div>
      <dl class="divide-hairline divide-y">
        <div class="row">
          <dt>{{ t("profile.username") }}</dt>
          <dd class="font-code">{{ username }}</dd>
        </div>
        <div class="row">
          <dt>{{ t("profile.displayName") }}</dt>
          <dd>
            <Transition mode="out-in" name="swap">
              <span :key="displayName ?? ''" class="truncate">{{
                displayName
              }}</span>
            </Transition>
            <Button
              icon="pi pi-pen-to-square"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="t('profile.editName')"
              @click="dialog.editDispName = true"></Button>
          </dd>
        </div>
        <div class="row">
          <dt>{{ t("profile.email") }}</dt>
          <dd>
            <Transition mode="out-in" name="swap">
              <span :key="email ?? ''" class="truncate">{{ email }}</span>
            </Transition>
            <Transition name="fade">
              <StatusPill
                v-if="isEmailConfirmed === false"
                v-tooltip.top="t('profile.emailUnconfirmedHint')"
                class="mr-auto shrink-0"
                tabindex="0"
                tone="warn"
                :aria-label="`${t('users.emailUnconfirmed')}: ${t('profile.emailUnconfirmedHint')}`"
                :label="t('users.emailUnconfirmed')" />
            </Transition>
            <Button
              icon="pi pi-pen-to-square"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="t('profile.editEmail')"
              @click="dialog.editEmail = true"></Button>
          </dd>
        </div>
      </dl>
      <Collapse :open="groups.length > 0">
        <dl class="border-hairline border-t">
          <div class="row">
            <dt>{{ t("nav.groups") }}</dt>
            <dd class="break-words">
              {{ groups.join(t("tokens.listSep")) }}
            </dd>
          </div>
        </dl>
      </Collapse>
    </Island>

    <!-- Password -->
    <Island
      class="rise self-start"
      style="--i: 1"
      :description="
        isPasswdInit === false
          ? t('profile.passwordInitHint')
          : t('profile.passwordHint')
      "
      :title="t('profile.passwordTitle')">
      <form class="flex flex-col gap-3" @submit.prevent="onSubmitNewPassword()">
        <!-- Lets password managers pair the credentials with this account -->
        <input
          autocomplete="username"
          class="sr-only"
          name="username"
          tabindex="-1"
          type="text"
          :value="username ?? ''"
          aria-hidden="true"
          readonly />
        <Field
          for="profile-new-passwd"
          required
          :label="t('profile.newPassword')">
          <Password
            v-model="passwd.new"
            input-class="w-full"
            input-id="profile-new-passwd"
            :disabled="passwd.busy"
            :input-props="{ autocomplete: 'new-password' }"
            :invalid="passwd.newInvalid"
            @focus="passwd.newInvalid = false"
            toggle-mask />
        </Field>
        <Collapse class="-mt-3" :open="isPasswdInit !== false || passkeyOnly">
          <div class="pt-3">
            <IdentityField
              v-model="passwd.old"
              input-id="profile-old-passwd"
              :disabled="passwd.busy"
              :invalid="passwd.oldInvalid"
              :label="t('profile.oldPassword')"
              :passkey-disabled="passwd.new.length === 0"
              @focus="passwd.oldInvalid = false"
              @passkey="onSubmitNewPassword" />
          </div>
        </Collapse>
        <SwapButton
          v-if="!passkeyOnly"
          class="self-end"
          icon="pi pi-check"
          type="submit"
          :label="
            isPasswdInit === false
              ? t('profile.confirmInit')
              : t('profile.setPassword')
          "
          :loading="passwd.busy" />
      </form>
    </Island>

    <!-- Passkeys -->
    <Island
      class="rise xl:col-span-2"
      style="--i: 2"
      :description="t('passkey.desc')"
      :title="t('passkey.title')">
      <PasskeyList />
    </Island>
  </div>

  <!-- Dialogs -->
  <EditDispNameDlg
    v-model:visible="dialog.editDispName"
    :value="displayName ?? ''" />
  <EditEmailDlg v-model:visible="dialog.editEmail" :value="email ?? ''" />
</template>

<style scoped>
.avatar {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 3.5rem;
  height: 3.5rem;
  border-radius: 20px;
  font-size: 1.375rem;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(160deg, #6b9ff7, #1a62d1);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.35),
    0 10px 24px -12px rgba(26, 98, 209, 0.8);
}
.row {
  display: grid;
  grid-template-columns: 8rem minmax(0, 1fr);
  gap: 1rem;
  align-items: center;
  min-height: 3rem;
  padding: 0.25rem 0;
}
.row dt {
  font-size: 0.875rem;
  color: var(--ink-muted);
}
.row dd {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  min-width: 0;
  color: var(--ink);
  font-size: 0.9375rem;
}
@media (max-width: 480px) {
  .row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
    padding: 0.5rem 0;
  }
}
</style>
