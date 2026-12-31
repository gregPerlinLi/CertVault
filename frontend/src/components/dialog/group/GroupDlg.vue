<script setup lang="ts">
// Create a group or change one: its role, and the groups of sign-in providers whose members belong to it
import type {
  ExternalGroup,
  GroupDTO,
  IdentityProof,
  OidcProviderSettingDTO
} from "@api/types";
import { createGroup, updateGroup } from "@api/superadmin/group";
import { getOidcSettings } from "@api/superadmin/oidc";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
/** Group to change; create one when undefined */
const { group } = defineProps<{ group?: GroupDTO }>();

// Emits
const emit = defineEmits<{ saved: [] }>();

/* Services */
const { t } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const form = reactive({
  name: "",
  description: "",
  role: 0 as 0 | 2 | 3,
  mappings: [] as (ExternalGroup & { key: number })[]
});
const providers = ref<OidcProviderSettingDTO[]>([]);
const password = ref("");
const busy = ref(false);
let nextKey = 0;

/* Computed */
const roles = computed(() => [
  { value: 0 as const, label: t("groups.noRole"), icon: "pi-minus" },
  { value: 2 as const, label: t("role.admin"), icon: "pi-briefcase" },
  { value: 3 as const, label: t("role.superadmin"), icon: "pi-crown" }
]);
const id = (m: ExternalGroup) => `${m.provider}\n${m.name.trim()}`;
/** Others will hand out the superadmin role from now on */
const needsProof = computed(() => {
  const known = new Set(group?.mappings.map(id));
  return (
    form.role === 3 &&
    (group?.role !== 3 || form.mappings.some((m) => !known.has(id(m))))
  );
});
const incomplete = computed(
  () =>
    !form.name.trim() ||
    form.mappings.some((m) => !m.provider || !m.name.trim())
);
/** Linked, but the provider's groups are not taken over */
const inactive = computed(() =>
  providers.value.filter(
    (p) => !p.groupSync && form.mappings.some((m) => m.provider === p.id)
  )
);

/* Actions */
const addMapping = () => {
  // Only when there is no doubt which one is meant
  const syncing = providers.value.filter((p) => p.groupSync);
  const likely = syncing.length > 0 ? syncing : providers.value;
  form.mappings.push({
    key: nextKey++,
    provider: likely.length === 1 ? likely[0].id : "",
    name: ""
  });
};
const save = async (proof: IdentityProof = { password: password.value }) => {
  if (busy.value || incomplete.value) {
    return;
  }
  busy.value = true;
  const draft = {
    name: form.name,
    description: form.description || null,
    role: form.role === 0 ? null : form.role,
    mappings: form.mappings.map(({ provider, name }) => ({ provider, name }))
  };
  const confirmation = needsProof.value ? proof : {};
  try {
    if (group) {
      await updateGroup({ uuid: group.uuid, group: draft, ...confirmation });
    } else {
      await createGroup({ group: draft, ...confirmation });
    }
    success(t(group ? "groups.updated" : "groups.created"));
    emit("saved");
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("groups.saveFailed"), 8000);
  }
  password.value = "";
  busy.value = false;
};

/* Watches */
watch(visible, async (open) => {
  password.value = "";
  if (!open) {
    return;
  }
  form.name = group?.name ?? "";
  form.description = group?.description ?? "";
  form.role = group?.role ?? 0;
  form.mappings = (group?.mappings ?? []).map((m) => ({
    ...m,
    key: nextKey++
  }));
  providers.value = (await getOidcSettings().catch(() => null)) ?? [];
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-sitemap"
    width="38rem"
    :closable="!busy"
    :subtitle="group?.name"
    :title="t(group ? 'groups.edit' : 'groups.create')">
    <form
      :id="`${uid}-form`"
      autocomplete="off"
      class="flex flex-col gap-5"
      @submit.prevent="save()">
      <div class="flex flex-col gap-4">
        <Field :for="`${uid}-name`" :label="t('groups.name')" required>
          <InputText
            :id="`${uid}-name`"
            v-model="form.name"
            maxlength="100"
            :disabled="busy" />
        </Field>
        <Field :for="`${uid}-desc`" :label="t('groups.description')">
          <InputText
            :id="`${uid}-desc`"
            v-model="form.description"
            maxlength="500"
            :disabled="busy" />
        </Field>
      </div>

      <fieldset class="form-section">
        <legend>{{ t("groups.role") }}</legend>
        <div
          class="gap-2 grid grid-cols-1 sm:grid-cols-3"
          role="radiogroup"
          :aria-label="t('groups.role')">
          <button
            v-for="r in roles"
            :key="r.value"
            class="role-opt"
            role="radio"
            type="button"
            :aria-checked="form.role === r.value"
            :disabled="busy"
            @click="form.role = r.value">
            <i class="pi" aria-hidden="true" :class="r.icon"></i>
            <span>{{ r.label }}</span>
          </button>
        </div>
        <p class="mt-2 text-ink-faint text-xs">{{ t("groups.roleHint") }}</p>
      </fieldset>

      <fieldset class="form-section">
        <legend>{{ t("groups.mappings") }}</legend>
        <p class="mb-3 text-ink-muted text-sm">
          {{
            providers.length > 0
              ? t("groups.mappingsHint")
              : t("groups.noProviders")
          }}
        </p>
        <TransitionGroup
          class="flex flex-col gap-2 relative"
          name="list"
          tag="ul">
          <li
            v-for="m in form.mappings"
            :key="m.key"
            class="flex gap-2 items-center">
            <Select
              v-model="m.provider"
              class="shrink-0 w-32 sm:w-44"
              option-label="name"
              option-value="id"
              :aria-label="t('groups.provider')"
              :disabled="busy"
              :options="providers"
              :placeholder="t('groups.provider')" />
            <InputText
              v-model="m.name"
              class="flex-1 font-code min-w-0"
              maxlength="255"
              spellcheck="false"
              :aria-label="t('groups.external')"
              :disabled="busy"
              :placeholder="t('groups.externalPlaceholder')" />
            <OperationButton
              icon="pi-trash"
              severity="danger"
              :label="t('groups.removeMapping')"
              @click="
                form.mappings = form.mappings.filter((x) => x.key !== m.key)
              " />
          </li>
        </TransitionGroup>
        <Button
          v-if="providers.length > 0"
          class="mt-2"
          icon="pi pi-plus"
          severity="secondary"
          size="small"
          type="button"
          variant="outlined"
          :disabled="busy || form.mappings.length >= 50"
          :label="t('groups.addMapping')"
          @click="addMapping"></Button>
        <Collapse :open="inactive.length > 0">
          <p
            class="flex gap-2 items-start pt-3 text-sm text-warn"
            role="status">
            <i class="mt-1 pi pi-info-circle" aria-hidden="true"></i>
            {{
              t("groups.syncOff", {
                names: inactive.map((p) => p.name).join(t("tokens.listSep"))
              })
            }}
          </p>
        </Collapse>
      </fieldset>

      <Collapse :open="needsProof">
        <div class="flex flex-col gap-3">
          <p class="flex gap-2 items-start text-ink text-sm" role="note">
            <i
              class="mt-1 pi pi-exclamation-triangle text-warn"
              aria-hidden="true"></i>
            {{
              t(
                form.mappings.length > 0
                  ? "groups.superadminLinked"
                  : "groups.superadminWarning"
              )
            }}
          </p>
          <IdentityField
            v-model="password"
            :disabled="busy"
            :input-id="`${uid}-password`"
            :passkey-disabled="incomplete"
            @passkey="save" />
        </div>
      </Collapse>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        type="submit"
        :disabled="incomplete || (needsProof && !password)"
        :form="`${uid}-form`"
        :label="t('common.save')"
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
  cursor: pointer;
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
