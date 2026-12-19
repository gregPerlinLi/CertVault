<script setup lang="ts">
import { createUsr } from "@/api/superadmin/user";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

/* Reactive */
const busy = ref(false);
const form = reactive({
  username: "",
  displayName: "",
  email: "",
  password: "",
  role: 1 as 1 | 2 | 3
});

/* Computed */
const options = computed(() => [
  { role: 1 as const, name: t("role.user"), icon: "pi-user" },
  { role: 2 as const, name: t("role.admin"), icon: "pi-briefcase" },
  { role: 3 as const, name: t("role.superadmin"), icon: "pi-shield" }
]);
const usernameInvalid = computed(
  () => form.username !== "" && /\s/.test(form.username)
);
const canSubmit = computed(
  () =>
    form.username !== "" &&
    !usernameInvalid.value &&
    form.displayName !== "" &&
    form.email !== "" &&
    form.password !== ""
);

/* Actions */
const submit = async () => {
  if (!canSubmit.value) {
    return;
  }
  busy.value = true;
  const msg = info(t("createUser.progress"));

  try {
    await createUsr({ ...form });
    visible.value = false;
    emits("success");
    success(t("createUser.done", { name: form.username }));
  } catch (err: unknown) {
    error((err as Error).message, t("createUser.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watches */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    Object.assign(form, {
      username: "",
      displayName: "",
      email: "",
      password: "",
      role: 1
    });
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-user-plus"
    width="32rem"
    :closable="!busy"
    :subtitle="t('createUser.subtitle')"
    :title="t('createUser.title')">
    <form
      id="create-user-form"
      class="flex flex-col gap-4"
      @submit.prevent="submit">
      <Field
        for="new-user-name"
        required
        :hint="t('createUser.usernameHint')"
        :label="t('users.col.username')">
        <InputText
          id="new-user-name"
          v-model.trim="form.username"
          autocapitalize="off"
          autocomplete="off"
          maxlength="50"
          spellcheck="false"
          :disabled="busy"
          :invalid="usernameInvalid"
          autofocus
          required />
      </Field>
      <Field
        for="new-user-display"
        required
        :label="t('users.col.displayName')">
        <InputText
          id="new-user-display"
          v-model.trim="form.displayName"
          autocomplete="off"
          :disabled="busy"
          required />
      </Field>
      <Field for="new-user-email" required :label="t('users.col.email')">
        <InputText
          id="new-user-email"
          v-model.trim="form.email"
          autocomplete="off"
          type="email"
          :disabled="busy"
          required />
      </Field>
      <Field
        for="new-user-passwd"
        required
        :hint="t('createUser.passwordHint')"
        :label="t('createUser.password')">
        <Password
          v-model="form.password"
          input-class="w-full"
          input-id="new-user-passwd"
          :disabled="busy"
          :feedback="false"
          :input-props="{ autocomplete: 'new-password' }"
          required
          toggle-mask />
      </Field>
      <fieldset class="form-section">
        <legend>{{ t("users.col.role") }}</legend>
        <div class="gap-2 grid grid-cols-1 sm:grid-cols-3" role="radiogroup">
          <button
            v-for="o in options"
            :key="o.role"
            class="role-opt"
            role="radio"
            type="button"
            :aria-checked="form.role === o.role"
            :disabled="busy"
            @click="form.role = o.role">
            <i class="pi" :class="o.icon"></i>
            <span>{{ o.name }}</span>
          </button>
        </div>
        <Collapse :open="form.role === 3">
          <p class="flex gap-2 items-center pt-2 text-warn text-xs">
            <i class="pi pi-exclamation-triangle"></i>
            {{ t("createUser.superadminWarn") }}
          </p>
        </Collapse>
      </fieldset>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="create-user-form"
        icon="pi pi-user-plus"
        type="submit"
        :disabled="!canSubmit"
        :label="t('createUser.submit')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.role-opt {
  display: flex;
  align-items: center;
  gap: 0.625rem;
  padding: 0.75rem 1rem;
  border-radius: 16px;
  font-size: 0.875rem;
  font-weight: 600;
  background: var(--well);
  border: 1px solid var(--hairline);
  color: var(--ink-muted);
  transition:
    background-color var(--dur-fast) ease,
    border-color var(--dur-fast) ease,
    color var(--dur-fast) ease;
}
.role-opt:hover {
  background: var(--accent-soft);
}
.role-opt:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.role-opt[aria-checked="true"] {
  color: var(--accent);
  background: var(--accent-soft);
  border-color: color-mix(in srgb, var(--accent), transparent 50%);
  box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--accent), transparent 60%);
}
</style>
