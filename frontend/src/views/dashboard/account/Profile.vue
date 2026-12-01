<script setup lang="ts">
/* Services */
const { t } = useI18n();
const { warn } = useNotify();

/* Stores */
const { username, displayName, email, displayRole, getRoleClass } =
  useUserStore();

/* Reactive */
const newPassword = ref("");
const newPasswordInvalid = ref(false);

const dialog = reactive({
  editDispName: false,
  editEmail: false,
  editPasswd: false
});

/* Computed */
const initials = computed(() =>
  (displayName.value ?? username.value ?? "?").trim().slice(0, 1).toUpperCase()
);

/* Action */
const onSubmitNewPassword = () => {
  if (newPassword.value.length === 0) {
    newPasswordInvalid.value = true;
    warn(t("profile.passwordRequired"));
    return;
  }
  dialog.editPasswd = true;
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
          <p class="font-semibold text-ink text-xl tracking-tight truncate">
            {{ displayName }}
          </p>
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
            <span class="truncate">{{ displayName }}</span>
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
            <span class="truncate">{{ email }}</span>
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
    </Island>

    <!-- Password -->
    <Island
      class="rise self-start"
      style="--i: 1"
      :description="t('profile.passwordHint')"
      :title="t('profile.passwordTitle')">
      <form class="flex flex-col gap-3" @submit.prevent="onSubmitNewPassword">
        <Field for="profile-new-passwd" :label="t('profile.newPassword')">
          <Password
            v-model="newPassword"
            input-class="w-full"
            input-id="profile-new-passwd"
            :input-props="{ autocomplete: 'new-password' }"
            :invalid="newPasswordInvalid"
            @focus="newPasswordInvalid = false"
            toggle-mask />
        </Field>
        <Button
          class="self-end"
          icon="pi pi-arrow-right"
          icon-pos="right"
          type="submit"
          :label="t('profile.setPassword')"></Button>
      </form>
    </Island>
  </div>

  <!-- Dialogs -->
  <EditDispNameDlg
    v-model:visible="dialog.editDispName"
    :value="displayName ?? ''" />
  <EditEmailDlg v-model:visible="dialog.editEmail" :value="email ?? ''" />
  <EditPasswdDlg
    v-model:visible="dialog.editPasswd"
    v-model:new-password="newPassword" />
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
