<script setup lang="ts">
// Replace the value of an API token; the old value stops working at once
import type { ApiTokenDTO, IdentityProof } from "@/api/types";
import type { TokenExpiry } from "./TokenExpiryField.vue";
import { rotateApiToken } from "@/api/user/token";
import { UNATTENDED, UNATTENDED_MAX_DAYS } from "@utils/token-permissions";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{ rotated: [token: string] }>();

// Properties
const { token } = defineProps<{ token?: ApiTokenDTO }>();

/* Services */
const { t, fmtDateTime } = useI18n();
const { warn, error } = useNotify();

/* Reactive */
const busy = ref(false);
const password = ref("");
/** days = -1: reset to the token's own lifetime */
const expiry = ref<TokenExpiry>({ days: -1, at: null, custom: false });

/* Computed */
const unattended = computed(
  () => token?.permissions.includes(UNATTENDED) ?? false
);
/** The token's lifetime, from its creation or last rotation to its expiry */
const lifetime = computed(() => {
  if (!token || token.expiresAt === null) {
    return null;
  }
  const start = new Date(token.rotatedAt ?? token.createdAt).getTime();
  return Math.max(new Date(token.expiresAt).getTime() - start, 86_400_000);
});
const resetPreview = computed(() =>
  lifetime.value === null
    ? t("tokens.neverExpires")
    : t("tokens.expiresOn", {
        date: fmtDateTime(new Date(Date.now() + lifetime.value))
      })
);

/* Actions */
const onSubmit = async (
  proof: IdentityProof = unattended.value ? { password: password.value } : {}
) => {
  if (!token) {
    return;
  }
  const e = expiry.value;
  if (e.custom && !e.at) {
    warn(t("tokens.expCustomRequired"));
    return;
  }
  busy.value = true;
  try {
    const rotated = await rotateApiToken({
      uuid: token.uuid,
      ...(e.custom
        ? { expiresAt: e.at!.toISOString() }
        : e.days >= 0
          ? { expiresInDays: e.days }
          : {}),
      ...proof,
      abort: { timeout: 20000 }
    });
    emits("rotated", rotated.token);
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("tokens.rotateFailed"));
  }
  password.value = "";
  busy.value = false;
};

/* Watch */
watch(visible, (open) => {
  if (open) {
    busy.value = false;
    password.value = "";
    expiry.value = { days: -1, at: null, custom: false };
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-sync"
    tone="danger"
    width="32rem"
    :closable="!busy"
    :subtitle="token?.name"
    :title="t('tokens.rotateTitle')">
    <form
      id="api-token-rotate"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit()">
      <p class="rotate-note text-sm" role="note">
        <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
        <span>{{ t("tokens.rotateNote") }}</span>
      </p>
      <Field for="api-token-rotate-expiry" :label="t('tokens.expiration')">
        <TokenExpiryField
          v-model="expiry"
          input-id="api-token-rotate-expiry"
          keep-option
          :keep-label="t('tokens.expReset')"
          :disabled="busy"
          :max-days="unattended ? UNATTENDED_MAX_DAYS : undefined" />
      </Field>
      <Collapse class="-mt-2" :open="!expiry.custom && expiry.days < 0">
        <p class="num text-ink-muted text-xs">
          {{ t("tokens.rotateReset") }} · {{ resetPreview }}
        </p>
      </Collapse>
      <IdentityField
        v-if="unattended"
        v-model="password"
        input-id="api-token-rotate-password"
        :disabled="busy"
        @passkey="onSubmit" />
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="api-token-rotate"
        icon="pi pi-sync"
        severity="danger"
        type="submit"
        :disabled="unattended && !password"
        :label="t('tokens.rotate')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.rotate-note {
  display: flex;
  gap: 0.625rem;
  align-items: flex-start;
  padding: 0.75rem 0.875rem;
  border-radius: 14px;
  color: var(--ink);
  background: var(--danger-soft);
}
.rotate-note .pi {
  margin-top: 0.15rem;
  color: var(--danger);
}
</style>
