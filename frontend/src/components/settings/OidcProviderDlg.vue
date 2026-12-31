<script setup lang="ts">
// Add a sign-in provider or change one. Changing one of the environment stores a copy that replaces it.
import type {
  IdentityProof,
  OidcProviderDraft,
  OidcProviderSettingDTO
} from "@api/types";
import { discoverOidc, saveOidcProvider } from "@api/superadmin/oidc";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
/** Provider to change; add one when undefined */
const { provider } = defineProps<{ provider?: OidcProviderSettingDTO }>();

// Emits
const emits = defineEmits<{ saved: [] }>();

/* Services */
const { t } = useI18n();
const { success, warn, error } = useNotify();
const uid = useId();

/* Reactive */
const empty = (): OidcProviderDraft => ({
  name: "",
  logo: "",
  enabled: true,
  clientId: "",
  clientSecret: "",
  scopes: "openid,email,profile",
  authMethod: "client_secret_basic",
  issuer: "",
  authorizationUri: "",
  tokenUri: "",
  userInfoUri: "",
  jwkSetUri: "",
  userNameAttribute: "",
  groupSync: false,
  groupClaim: "groups",
  groupAutoCreate: false
});
const id = ref("");
const form = ref(empty());
const password = ref("");
const busy = ref(false);
const discovering = ref(false);

/* Computed */
const idProblem = computed(() =>
  id.value !== "" && !/^[a-z0-9][a-z0-9_-]{0,49}$/.test(id.value)
    ? t("oidc.idInvalid")
    : undefined
);
const redirectUri = computed(
  () =>
    provider?.redirectUri ??
    `${location.origin}/api/v1/auth/oauth/callback/${id.value || "…"}`
);
const isOidc = computed(() =>
  form.value.scopes.split(/[,\s]+/).includes("openid")
);
const authMethods = [
  { value: "client_secret_basic", label: "HTTP Basic (client_secret_basic)" },
  { value: "client_secret_post", label: "POST (client_secret_post)" }
];
const incomplete = computed(() => {
  const f = form.value;
  return (
    id.value === "" ||
    !!idProblem.value ||
    !f.name ||
    !f.clientId ||
    !f.scopes ||
    !f.authorizationUri ||
    !f.tokenUri ||
    (isOidc.value ? !f.jwkSetUri : !f.userInfoUri)
  );
});

/* Actions */
const discover = async () => {
  discovering.value = true;
  try {
    Object.assign(form.value, await discoverOidc(form.value.issuer));
    success(t("oidc.discovered"));
  } catch (err: unknown) {
    error((err as Error).message, t("oidc.discoverFailed"), 8000);
  }
  discovering.value = false;
};
const copyRedirect = async () => {
  try {
    await navigator.clipboard.writeText(redirectUri.value);
    success(t("common.copied"));
  } catch {
    warn(t("common.copyFailed"));
  }
};
const save = async (proof: IdentityProof) => {
  busy.value = true;
  try {
    await saveOidcProvider({
      id: id.value,
      create: !provider,
      provider: {
        ...form.value,
        clientSecret: form.value.clientSecret || undefined
      },
      ...proof
    });
    success(t("oidc.saved"));
    emits("saved");
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("oidc.saveFailed"), 8000);
  }
  password.value = "";
  busy.value = false;
};

/* Watches */
watch(visible, (open) => {
  password.value = "";
  if (!open) {
    form.value.clientSecret = "";
    return;
  }
  id.value = provider?.id ?? "";
  const values = empty();
  if (provider) {
    for (const key of Object.keys(values) as (keyof OidcProviderDraft)[]) {
      if (key !== "clientSecret") {
        (values as unknown as Record<string, unknown>)[key] = provider[key];
      }
    }
  }
  form.value = values;
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-sign-in"
    width="42rem"
    :closable="!busy"
    :subtitle="provider ? provider.id : t('oidc.addSubtitle')"
    :title="provider ? t('oidc.edit') : t('oidc.add')">
    <form
      :id="`${uid}-form`"
      autocomplete="off"
      class="flex flex-col gap-5"
      @submit.prevent="save({ password })">
      <p
        v-if="provider?.source === 'ENVIRONMENT'"
        class="flex gap-2 items-start text-ink-muted text-sm">
        <i class="mt-1 pi pi-info-circle" aria-hidden="true"></i>
        {{ t("oidc.envNote") }}
      </p>

      <fieldset class="form-section">
        <legend>{{ t("oidc.secDisplay") }}</legend>
        <div class="gap-4 grid sm:grid-cols-2">
          <Field :for="`${uid}-name`" :label="t('oidc.name')" required>
            <InputText
              :id="`${uid}-name`"
              v-model.trim="form.name"
              maxlength="100"
              :disabled="busy"
              :placeholder="t('oidc.namePlaceholder')" />
          </Field>
          <Field
            :error="idProblem"
            :for="`${uid}-id`"
            :hint="provider ? undefined : t('oidc.idHint')"
            :label="t('oidc.id')"
            required>
            <InputText
              :id="`${uid}-id`"
              v-model.trim="id"
              class="font-code"
              maxlength="50"
              placeholder="keycloak"
              spellcheck="false"
              :disabled="busy || !!provider"
              :invalid="!!idProblem" />
          </Field>
          <Field
            class="sm:col-span-2"
            :for="`${uid}-logo`"
            :hint="t('logo.hint')"
            :label="t('oidc.logo')">
            <LogoField
              v-model="form.logo"
              :disabled="busy"
              :input-id="`${uid}-logo`" />
          </Field>
        </div>
      </fieldset>

      <fieldset class="form-section">
        <legend>{{ t("oidc.secClient") }}</legend>
        <div class="flex flex-col gap-4">
          <div class="px-3.5 py-2.5 rounded-[14px] well">
            <div class="flex gap-2 items-center">
              <p class="flex-1 min-w-0">
                <span class="block text-ink-muted text-xs">{{
                  t("oidc.redirect")
                }}</span>
                <code class="break-all font-code text-ink text-sm">{{
                  redirectUri
                }}</code>
              </p>
              <Button
                class="shrink-0"
                icon="pi pi-copy"
                severity="secondary"
                size="small"
                type="button"
                variant="text"
                :aria-label="t('common.copy')"
                :disabled="!id"
                @click="copyRedirect"></Button>
            </div>
          </div>
          <div class="gap-4 grid sm:grid-cols-2">
            <Field :for="`${uid}-client`" :label="t('oidc.clientId')" required>
              <InputText
                :id="`${uid}-client`"
                v-model.trim="form.clientId"
                spellcheck="false"
                :disabled="busy" />
            </Field>
            <Field
              :for="`${uid}-secret`"
              :hint="provider?.hasSecret ? t('oidc.secretHint') : undefined"
              :label="t('oidc.clientSecret')">
              <Password
                v-model="form.clientSecret"
                input-class="w-full"
                :disabled="busy"
                :feedback="false"
                :input-id="`${uid}-secret`"
                :input-props="{ autocomplete: 'off' }"
                :placeholder="
                  provider?.hasSecret ? t('oidc.secretKept') : undefined
                "
                fluid
                toggle-mask />
            </Field>
            <Field
              :for="`${uid}-scopes`"
              :hint="t('oidc.scopesHint')"
              :label="t('oidc.scopes')"
              required>
              <InputText
                :id="`${uid}-scopes`"
                v-model="form.scopes"
                spellcheck="false"
                :disabled="busy" />
            </Field>
            <Field :for="`${uid}-method`" :label="t('oidc.authMethod')">
              <Select
                v-model="form.authMethod"
                class="w-full"
                option-label="label"
                option-value="value"
                :disabled="busy"
                :label-id="`${uid}-method`"
                :options="authMethods" />
            </Field>
          </div>
        </div>
      </fieldset>

      <fieldset class="form-section">
        <legend>{{ t("oidc.secEndpoints") }}</legend>
        <div class="flex flex-col gap-4">
          <Field
            :for="`${uid}-issuer`"
            :hint="t('oidc.issuerHint')"
            :label="t('oidc.issuer')">
            <div class="flex flex-col gap-2 sm:flex-row">
              <InputText
                :id="`${uid}-issuer`"
                v-model.trim="form.issuer"
                class="flex-1 min-w-0"
                placeholder="https://id.example.com/realms/main"
                spellcheck="false"
                :disabled="busy || discovering" />
              <Button
                class="shrink-0"
                icon="pi pi-download"
                severity="secondary"
                type="button"
                variant="outlined"
                :disabled="busy || !form.issuer"
                :label="t('oidc.discover')"
                :loading="discovering"
                @click="discover"></Button>
            </div>
          </Field>
          <Field
            v-for="[key, label, required] in [
              ['authorizationUri', t('oidc.authorizationUri'), true],
              ['tokenUri', t('oidc.tokenUri'), true],
              ['userInfoUri', t('oidc.userInfoUri'), !isOidc],
              ['jwkSetUri', t('oidc.jwkSetUri'), isOidc]
            ] as const"
            :key="key"
            :for="`${uid}-${key}`"
            :label="label"
            :required="required">
            <InputText
              :id="`${uid}-${key}`"
              v-model.trim="form[key]"
              placeholder="https://"
              spellcheck="false"
              :disabled="busy" />
          </Field>
          <Field
            :for="`${uid}-attr`"
            :hint="t('oidc.attributeHint')"
            :label="t('oidc.attribute')">
            <InputText
              :id="`${uid}-attr`"
              v-model.trim="form.userNameAttribute"
              spellcheck="false"
              :disabled="busy"
              :placeholder="isOidc ? 'sub' : 'id'" />
          </Field>
        </div>
      </fieldset>

      <fieldset class="form-section">
        <legend>{{ t("oidc.secGroups") }}</legend>
        <div class="flex gap-3 items-center justify-between">
          <label class="cursor-pointer flex flex-col" :for="`${uid}-sync`">
            <span class="font-medium text-ink text-sm">{{
              t("oidc.groupSync")
            }}</span>
            <span class="font-normal text-ink-muted text-xs">{{
              t("oidc.groupSyncHint")
            }}</span>
          </label>
          <ToggleSwitch
            v-model="form.groupSync"
            class="shrink-0"
            :disabled="busy"
            :input-id="`${uid}-sync`" />
        </div>
        <Collapse :open="form.groupSync">
          <div class="flex flex-col gap-4 pt-4">
            <Field
              :for="`${uid}-claim`"
              :hint="t('oidc.groupClaimHint')"
              :label="t('oidc.groupClaim')">
              <InputText
                :id="`${uid}-claim`"
                v-model.trim="form.groupClaim"
                class="font-code"
                maxlength="200"
                placeholder="groups"
                spellcheck="false"
                :disabled="busy" />
            </Field>
            <div class="flex gap-3 items-center justify-between">
              <label class="cursor-pointer flex flex-col" :for="`${uid}-auto`">
                <span class="font-medium text-ink text-sm">{{
                  t("oidc.groupAutoCreate")
                }}</span>
                <span class="font-normal text-ink-muted text-xs">{{
                  t("oidc.groupAutoCreateHint")
                }}</span>
              </label>
              <ToggleSwitch
                v-model="form.groupAutoCreate"
                class="shrink-0"
                :disabled="busy"
                :input-id="`${uid}-auto`" />
            </div>
          </div>
        </Collapse>
        <Collapse :open="!!provider?.groupSync && !form.groupSync">
          <p
            class="flex gap-2 items-start pt-3 text-sm text-warn"
            role="status">
            <i class="mt-1 pi pi-exclamation-triangle" aria-hidden="true"></i>
            {{ t("oidc.groupSyncOff") }}
          </p>
        </Collapse>
      </fieldset>

      <div class="flex gap-3 items-center justify-between">
        <label class="cursor-pointer flex flex-col" :for="`${uid}-enabled`">
          <span class="font-medium text-ink text-sm">{{
            t("oidc.enabled")
          }}</span>
          <span class="font-normal text-ink-muted text-xs">{{
            t("oidc.enabledHint")
          }}</span>
        </label>
        <ToggleSwitch
          v-model="form.enabled"
          class="shrink-0"
          :disabled="busy"
          :input-id="`${uid}-enabled`" />
      </div>

      <p class="text-ink-muted text-sm" role="note">{{ t("oidc.trust") }}</p>
      <IdentityField
        v-model="password"
        :disabled="busy"
        :input-id="`${uid}-password`"
        :passkey-disabled="incomplete"
        @passkey="save" />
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
        :disabled="incomplete || !password"
        :form="`${uid}-form`"
        :label="t('common.save')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
