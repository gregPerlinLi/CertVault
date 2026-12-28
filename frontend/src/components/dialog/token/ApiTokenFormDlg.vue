<script setup lang="ts">
// Create an API token, or edit the name, permissions and expiry of one; the value never changes here
import type {
  ApiTokenDTO,
  ApiTokenPermission,
  ApiTokenScope,
  IdentityProof
} from "@/api/types";
import type { TokenExpiry } from "./TokenExpiryField.vue";
import {
  TOKEN_PERMISSIONS,
  UNATTENDED,
  UNATTENDED_MAX_DAYS,
  permissionKey
} from "@utils/token-permissions";
import { createApiToken, updateApiToken } from "@/api/user/token";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{
  /** A new token value to show once (create only) */
  created: [token: string];
  saved: [];
}>();

// Properties
/** Token to edit; create a new one when undefined */
const { token } = defineProps<{ token?: ApiTokenDTO }>();

/* Services */
const { t } = useI18n();
const { success, warn, error } = useNotify();

/* Stores */
const { isAdmin, isSuperadmin } = useUserStore();

/* Reactive */
const busy = ref(false);
const nameInvalid = ref(false);
const password = ref("");
const form = reactive({
  name: "",
  scopes: ["read"] as ApiTokenScope[],
  permissions: [] as ApiTokenPermission[],
  expiry: { days: 90, at: null, custom: false } as TokenExpiry
});
/** Scopes whose second-level permissions are shown */
const expanded = reactive<Record<ApiTokenScope, boolean>>({
  read: false,
  write: false,
  admin: false
});

/* Computed */
const editing = computed(() => token !== undefined);
const scopeOptions = computed(() =>
  [
    {
      value: "read" as ApiTokenScope,
      description: t("tokens.scopeRead")
    },
    {
      value: "write" as ApiTokenScope,
      description: t("tokens.scopeWrite")
    },
    {
      value: "admin" as ApiTokenScope,
      description: t("tokens.scopeAdmin")
    }
  ].filter((s) => s.value !== "admin" || isAdmin.value || isSuperadmin.value)
);
/** Role of the signed-in user: 1 user, 2 admin, 3 superadmin */
const myRole = computed(() => (isSuperadmin.value ? 3 : isAdmin.value ? 2 : 1));
const permissionsOf = (scope: ApiTokenScope) =>
  TOKEN_PERMISSIONS.filter(
    (p) => p.scope === scope && p.minRole <= myRole.value
  );
/** Selected permissions that narrow a scope (explicit ones only add) */
const narrowing = (scope: ApiTokenScope) =>
  permissionsOf(scope).filter(
    (p) => !p.explicit && form.permissions.includes(p.value)
  ).length;

const unattended = computed(
  () => form.scopes.includes("write") && form.permissions.includes(UNATTENDED)
);
/** Whether the server asks who is there: granting the permission, or a new expiry of such a token */
const needsProof = computed(
  () =>
    unattended.value &&
    (!token?.permissions.includes(UNATTENDED) ||
      form.expiry.custom ||
      form.expiry.days >= 0)
);

/* Actions */
/** Request fields for the chosen lifetime; nothing when kept (editing) */
const expiryParams = () => {
  const e = form.expiry;
  if (e.custom) {
    return e.at ? { expiresAt: e.at.toISOString() } : null;
  }
  return e.days < 0 ? {} : { expiresInDays: e.days };
};
const onSubmit = async (proof?: IdentityProof) => {
  if (form.name.length === 0) {
    nameInvalid.value = true;
    warn(t("tokens.nameRequired"));
    return;
  }
  if (form.scopes.length === 0) {
    warn(t("tokens.scopeRequired"));
    return;
  }
  const expiry = expiryParams();
  if (expiry === null) {
    warn(t("tokens.expCustomRequired"));
    return;
  }
  const confirmation = needsProof.value
    ? (proof ?? { password: password.value })
    : {};
  // Only permissions of selected scopes
  const permissions = form.permissions.filter((v) =>
    form.scopes.includes(TOKEN_PERMISSIONS.find((p) => p.value === v)!.scope)
  );
  busy.value = true;
  try {
    if (token) {
      await updateApiToken({
        uuid: token.uuid,
        name: form.name,
        scopes: form.scopes,
        permissions,
        ...expiry,
        ...confirmation,
        abort: { timeout: 20000 }
      });
      success(t("tokens.saved"));
      emits("saved");
      visible.value = false;
    } else {
      const created = await createApiToken({
        name: form.name,
        scopes: form.scopes,
        permissions,
        ...expiry,
        ...confirmation,
        abort: { timeout: 20000 }
      });
      emits("created", created.token);
      visible.value = false;
    }
  } catch (err: unknown) {
    error(
      (err as Error).message,
      token ? t("tokens.saveFailed") : t("tokens.createFailed")
    );
  }
  password.value = "";
  busy.value = false;
};

/* Watch */
// "Never" and long lifetimes are not offered with this permission
watch(unattended, (on) => {
  const { days, custom } = form.expiry;
  if (on && !custom && (days === 0 || days > UNATTENDED_MAX_DAYS)) {
    form.expiry = { days: 90, at: null, custom: false };
  }
});
watch(visible, (open) => {
  if (!open) {
    return;
  }
  busy.value = false;
  nameInvalid.value = false;
  password.value = "";
  form.name = token?.name ?? "";
  form.scopes = token ? [...token.scopes] : ["read"];
  form.permissions = token ? [...token.permissions] : [];
  form.expiry = token
    ? { days: -1, at: null, custom: false }
    : { days: 90, at: null, custom: false };
  // Show the permissions that already narrow a scope
  for (const s of ["read", "write", "admin"] as ApiTokenScope[]) {
    expanded[s] = form.permissions.some(
      (v) => TOKEN_PERMISSIONS.find((p) => p.value === v)?.scope === s
    );
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    width="36rem"
    :closable="!busy"
    :icon="editing ? 'pi-pencil' : 'pi-key'"
    :subtitle="editing ? token?.name : t('tokens.dlgSubtitle')"
    :title="editing ? t('tokens.editTitle') : t('tokens.dlgTitle')">
    <form
      id="api-token-form"
      class="flex flex-col gap-5"
      @submit.prevent="onSubmit()">
      <Field for="api-token-name" required :label="t('tokens.name')">
        <InputText
          id="api-token-name"
          v-model.trim="form.name"
          maxlength="100"
          :disabled="busy"
          :invalid="nameInvalid"
          :placeholder="t('tokens.namePlaceholder')"
          autofocus
          @input="nameInvalid = false" />
      </Field>
      <fieldset class="form-section">
        <legend>{{ t("tokens.scopes") }}</legend>
        <div class="flex flex-col gap-2">
          <div
            v-for="opt in scopeOptions"
            :key="opt.value"
            class="scope-card"
            :class="{ on: form.scopes.includes(opt.value) }">
            <div class="flex gap-3 items-center">
              <Checkbox
                v-model="form.scopes"
                :disabled="busy"
                :input-id="`api-token-scope-${opt.value}`"
                :value="opt.value" />
              <label
                class="cursor-pointer flex flex-1 flex-col min-w-0"
                :for="`api-token-scope-${opt.value}`">
                <code class="font-code font-semibold text-ink text-sm">{{
                  opt.value
                }}</code>
                <span class="text-ink-muted text-xs">{{
                  opt.description
                }}</span>
              </label>
              <button
                class="perm-toggle"
                type="button"
                :aria-controls="`api-token-perms-${opt.value}`"
                :aria-expanded="expanded[opt.value]"
                :data-open="expanded[opt.value] || undefined"
                :data-shown="form.scopes.includes(opt.value) || undefined"
                :disabled="busy || !form.scopes.includes(opt.value)"
                :tabindex="form.scopes.includes(opt.value) ? 0 : -1"
                @click="expanded[opt.value] = !expanded[opt.value]">
                <Transition mode="out-in" name="count">
                  <span :key="narrowing(opt.value)">{{
                    narrowing(opt.value) === 0
                      ? t("tokens.scopeAll")
                      : t("tokens.scopeSome", { n: narrowing(opt.value) })
                  }}</span>
                </Transition>
                <i
                  class="perm-chevron pi pi-chevron-down"
                  aria-hidden="true"></i>
              </button>
            </div>
            <Collapse
              :id="`api-token-perms-${opt.value}`"
              :open="form.scopes.includes(opt.value) && expanded[opt.value]">
              <div class="perm-list">
                <p class="text-ink-muted text-xs">
                  {{ t("tokens.permHint") }}
                </p>
                <label
                  v-for="(p, i) in permissionsOf(opt.value)"
                  :key="p.value"
                  class="perm-opt"
                  :style="{ '--i': i }"
                  :class="{
                    key: p.explicit,
                    on: form.permissions.includes(p.value)
                  }"
                  :for="`api-token-perm-${p.value}`">
                  <svg class="perm-outline" aria-hidden="true">
                    <rect pathLength="1" />
                  </svg>
                  <Checkbox
                    v-model="form.permissions"
                    :disabled="busy"
                    :input-id="`api-token-perm-${p.value}`"
                    :value="p.value" />
                  <span class="flex flex-col min-w-0">
                    <span class="flex flex-wrap gap-x-2 items-baseline">
                      <span class="font-medium text-ink text-sm">{{
                        t(`tokens.perm.${permissionKey(p.value)}`)
                      }}</span>
                      <code class="font-code text-ink-faint text-[0.6875rem]">{{
                        p.value
                      }}</code>
                    </span>
                    <span class="text-ink-muted text-xs">{{
                      t(`tokens.permDesc.${permissionKey(p.value)}`)
                    }}</span>
                    <span
                      v-if="p.explicit"
                      class="flex gap-1 items-center mt-0.5 text-warn text-xs">
                      <i
                        class="pi pi-lock text-[0.625rem]"
                        aria-hidden="true"></i>
                      {{ t("tokens.explicitHint") }}
                    </span>
                  </span>
                </label>
              </div>
            </Collapse>
          </div>
        </div>
      </fieldset>
      <Field
        for="api-token-expiry"
        :hint="editing ? t('tokens.editExpiryHint') : undefined"
        :label="t('tokens.expiration')">
        <TokenExpiryField
          v-model="form.expiry"
          input-id="api-token-expiry"
          :disabled="busy"
          :keep-option="editing"
          :max-days="unattended ? UNATTENDED_MAX_DAYS : undefined" />
      </Field>
      <Collapse class="-mt-3" :open="needsProof">
        <div class="flex flex-col gap-3 pt-3">
          <p class="flex gap-2 items-start text-ink-muted text-xs" role="note">
            <i
              class="mt-0.5 pi pi-exclamation-triangle text-warn"
              aria-hidden="true"></i>
            {{ t("tokens.unattendedNote") }}
          </p>
          <IdentityField
            v-model="password"
            input-id="api-token-password"
            :disabled="busy"
            :passkey-disabled="form.name.length === 0"
            @passkey="onSubmit" />
        </div>
      </Collapse>
      <p v-if="editing" class="flex gap-2 items-start text-ink-muted text-xs">
        <i class="mt-0.5 pi pi-info-circle" aria-hidden="true"></i>
        {{ t("tokens.editNote") }}
      </p>
    </form>

    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="api-token-form"
        type="submit"
        :icon="editing ? 'pi pi-check' : 'pi pi-key'"
        :disabled="needsProof && !password"
        :label="editing ? t('common.save') : t('tokens.create')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.scope-card {
  display: flex;
  flex-direction: column;
  padding: 0.625rem 0.875rem;
  border-radius: 14px;
  border: 1px solid var(--hairline);
  background: var(--well);
  transition:
    border-color var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out),
    box-shadow var(--dur) var(--ease-out);
}
/* Spacing lives inside the collapsing area, so nothing jumps when it opens or closes */
.perm-list {
  display: flex;
  flex-direction: column;
  gap: 0.375rem;
  margin-top: 0.625rem;
  padding: 0.625rem 0 0.25rem 2.25rem;
  border-top: 1px solid var(--hairline);
}

/* Toggle: fades in when its scope is selected, the chevron turns when open */
.perm-toggle {
  display: inline-flex;
  flex-shrink: 0;
  gap: 0.375rem;
  align-items: center;
  min-height: 2rem;
  padding: 0.25rem 0.625rem;
  border-radius: 999px;
  font-size: 0.8125rem;
  color: var(--ink-muted);
  opacity: 0;
  transform: translateX(6px);
  pointer-events: none;
  transition:
    opacity var(--dur-fast) var(--ease-out),
    transform var(--dur) var(--ease-out),
    background-color var(--dur-fast) ease,
    color var(--dur-fast) ease;
}
.perm-toggle[data-shown] {
  opacity: 1;
  transform: none;
  pointer-events: auto;
}
.perm-toggle:hover:not(:disabled) {
  color: var(--ink);
  background: color-mix(in srgb, var(--accent-soft), transparent 20%);
}
.perm-toggle:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.perm-toggle[data-open] {
  color: var(--accent);
}
.perm-chevron {
  font-size: 0.6875rem;
  transition: transform var(--dur) var(--ease-out);
}
.perm-toggle[data-open] .perm-chevron {
  transform: rotate(180deg);
}
/* The "All / N selected" label swaps with a short vertical slide */
.count-enter-active,
.count-leave-active {
  transition:
    opacity var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out);
}
.count-enter-from {
  opacity: 0;
  transform: translateY(4px);
}
.count-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

/* Permission rows settle in one after another when the list opens */
.perm-opt {
  transition:
    opacity var(--dur) var(--ease-out),
    transform var(--dur) var(--ease-out),
    background-color var(--dur-fast) ease;
}
.disclosure:not([data-open]) .perm-opt {
  opacity: 0;
  transform: translateY(-4px);
}
.disclosure[data-open] .perm-opt {
  transition-delay:
    calc(var(--i, 0) * 25ms + 60ms), calc(var(--i, 0) * 25ms + 60ms), 0ms;
}
.perm-opt {
  position: relative;
  display: flex;
  gap: 0.625rem;
  align-items: flex-start;
  padding: 0.375rem 0.5rem;
  border-radius: 10px;
  cursor: pointer;
}
.perm-opt:hover {
  background: color-mix(in srgb, var(--accent-soft), transparent 40%);
}
.perm-opt:has(input:focus-visible) {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
/* The outline of a selected row is drawn clockwise from the checkbox corner, and runs back when cleared */
.perm-outline {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.perm-outline rect {
  x: 0.75px;
  y: 0.75px;
  width: calc(100% - 1.5px);
  height: calc(100% - 1.5px);
  rx: 9.25px;
  fill: none;
  stroke: var(--accent);
  stroke-width: 1.5px;
  stroke-dasharray: 1 1;
  stroke-dashoffset: 1;
  opacity: 0;
  /* Hidden only once it has run back, otherwise a dot stays at the start */
  transition:
    stroke-dashoffset var(--dur-slow) var(--ease-out),
    opacity var(--dur-fast) ease calc(var(--dur-slow) - var(--dur-fast));
}
.perm-opt.on .perm-outline rect {
  stroke-dashoffset: 0;
  opacity: 1;
  transition:
    stroke-dashoffset var(--dur-slow) var(--ease-out),
    opacity 1ms;
}
.perm-opt.key {
  background: color-mix(
    in srgb,
    var(--warn-soft, var(--well)),
    transparent 30%
  );
}
@media (max-width: 30rem) {
  .perm-list {
    padding-left: 0.25rem;
  }
}
.scope-card.on {
  border-color: color-mix(in srgb, var(--accent) 55%, transparent);
  background: var(--accent-soft);
}
</style>
