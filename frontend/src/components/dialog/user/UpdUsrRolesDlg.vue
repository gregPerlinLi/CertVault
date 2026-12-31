<script setup lang="ts">
import type { UserProfileDTO } from "@/api/types";
import { updateMultiUsrRoles } from "@/api/superadmin/user";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const props = defineProps<{ users: UserProfileDTO[] }>();

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, info, error, warn, remove } = useNotify();

/* Reactive */
const busy = ref(false);
const role = ref<1 | 2>(1);

/* Computed */
const options = computed(() => [
  { role: 1 as const, name: t("role.user"), icon: "pi-user" },
  { role: 2 as const, name: t("role.admin"), icon: "pi-briefcase" }
]);

/** Users whose role in effect comes from a group and stays higher than the new one */
const raised = computed(
  () =>
    props.users.filter((u) => u.role > u.ownRole && u.role > role.value).length
);

/* Actions */
const submit = async () => {
  if (props.users.some(({ ownRole }) => ownRole === 3)) {
    warn(t("roles.noSuperadmin"));
    return;
  }

  busy.value = true;
  const msg = info(t("roles.progress"));

  try {
    await updateMultiUsrRoles({
      usernames: props.users.map(({ username }) => username),
      role: role.value
    });
    emits("success");
    visible.value = false;
    success(t("roles.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("roles.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watches */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    role.value = 1;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-id-card"
    width="28rem"
    :closable="!busy"
    :subtitle="t('roles.subtitle', { n: users.length })"
    :title="t('roles.title')">
    <fieldset class="form-section">
      <legend>{{ t("roles.label") }}</legend>
      <div class="gap-2 grid grid-cols-2" role="radiogroup">
        <button
          v-for="o in options"
          :key="o.role"
          class="role-opt"
          role="radio"
          type="button"
          :aria-checked="role === o.role"
          @click="role = o.role">
          <i class="pi" :class="o.icon"></i>
          <span>{{ o.name }}</span>
        </button>
      </div>
      <Collapse :open="raised > 0">
        <p class="flex gap-2 items-start pt-3 text-ink-muted text-sm">
          <i class="mt-1 pi pi-info-circle" aria-hidden="true"></i>
          {{ t("roles.raised", { n: raised }) }}
        </p>
      </Collapse>
    </fieldset>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        :label="t('common.update')"
        :loading="busy"
        @click="submit"></Button>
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
.role-opt[aria-checked="true"] {
  color: var(--accent);
  background: var(--accent-soft);
  border-color: color-mix(in srgb, var(--accent), transparent 50%);
  box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--accent), transparent 60%);
}
</style>
