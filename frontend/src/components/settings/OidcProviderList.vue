<script setup lang="ts">
// Sign-in providers: those of the environment and those managed here
import type { IdentityProof, OidcProviderSettingDTO } from "@api/types";
import { deleteOidcProvider, getOidcSettings } from "@api/superadmin/oidc";

/* Services */
const { t, fmtDateTime } = useI18n();
const { success, error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();
const uid = useId();

/* Stores */
const { loadOidcProviders } = useCommonStore();

/* Reactive */
const providers = ref<OidcProviderSettingDTO[]>([]);
const loading = ref(true);
const failed = ref(false);
const formVisible = ref(false);
const removeVisible = ref(false);
const removing = ref(false);
const password = ref("");
const target = ref<OidcProviderSettingDTO>();

/* Computed */
const restores = computed(() => target.value?.source === "REPLACED");

/* Actions */
const load = async () => {
  try {
    providers.value =
      (await getOidcSettings({ abort: { signal: getSignal() } })) ?? [];
    failed.value = false;
  } catch (err: unknown) {
    if (isActive.value) {
      failed.value = true;
      error((err as Error).message, t("oidc.loadFailed"));
    }
  }
  loading.value = false;
};
/** The sign-in page shows the new buttons without reloading */
const refresh = () =>
  Promise.all([load(), loadOidcProviders().catch(() => undefined)]);
const openForm = (p?: OidcProviderSettingDTO) => {
  target.value = p;
  formVisible.value = true;
};
const openRemove = (p: OidcProviderSettingDTO) => {
  target.value = p;
  password.value = "";
  removeVisible.value = true;
};
const remove = async (proof: IdentityProof) => {
  removing.value = true;
  try {
    await deleteOidcProvider(target.value!.id, proof);
    success(t(restores.value ? "oidc.restored" : "oidc.deleted"));
    removeVisible.value = false;
    await refresh();
  } catch (err: unknown) {
    error((err as Error).message, t("oidc.deleteFailed"));
  }
  password.value = "";
  removing.value = false;
};

/* Hooks */
onMounted(load);
</script>

<template>
  <div class="flex flex-col gap-3">
    <Transition mode="out-in" name="fade">
      <Skeleton v-if="loading" border-radius="14px" height="4rem" />
      <div v-else-if="failed">
        <Button
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="outlined"
          :label="t('common.retry')"
          @click="load"></Button>
      </div>
      <div v-else class="flex flex-col gap-3">
        <TransitionGroup
          class="flex flex-col gap-2 relative"
          name="list"
          tag="ul">
          <li v-if="providers.length === 0" key="" class="provider empty">
            {{ t("oidc.empty") }}
          </li>
          <li v-for="p in providers" :key="p.id" class="provider">
            <span class="logo" aria-hidden="true">
              <img v-if="p.logo" alt="" :src="p.logo" />
              <i v-else class="pi pi-sign-in text-ink-faint"></i>
            </span>
            <div class="flex-1 min-w-0">
              <div class="flex flex-wrap gap-x-2 gap-y-1 items-center">
                <span class="break-words font-medium min-w-0 text-ink">{{
                  p.name
                }}</span>
                <StatusPill
                  dot
                  :label="
                    p.problem
                      ? t('oidc.broken')
                      : p.enabled
                        ? t('oidc.on')
                        : t('oidc.off')
                  "
                  :tone="
                    p.problem ? 'danger' : p.enabled ? 'success' : 'muted'
                  " />
                <StatusPill
                  v-if="p.source !== 'WEB'"
                  tone="muted"
                  :label="
                    p.source === 'REPLACED'
                      ? t('oidc.replaced')
                      : t('settings.fromEnv')
                  " />
              </div>
              <p class="break-all text-ink-muted text-xs">
                <code class="font-code">{{ p.id }}</code> · {{ p.clientId }} ·
                {{ t("oidc.linked", { n: p.linkedUsers }) }}
                <template v-if="p.updatedAt">
                  ·
                  {{
                    t("settings.updatedBy", {
                      name: p.updatedBy ?? "—",
                      date: fmtDateTime(p.updatedAt)
                    })
                  }}
                </template>
              </p>
              <p v-if="p.problem" class="text-danger text-xs" role="alert">
                {{ p.problem }}
              </p>
            </div>
            <div class="flex shrink-0">
              <OperationButton
                icon="pi-pencil"
                :label="t('oidc.edit')"
                @click="openForm(p)" />
              <OperationButton
                v-if="p.source === 'REPLACED'"
                icon="pi-undo"
                :label="t('oidc.restore')"
                @click="openRemove(p)" />
              <OperationButton
                v-else-if="p.source === 'WEB'"
                icon="pi-trash"
                severity="danger"
                :label="t('oidc.delete')"
                @click="openRemove(p)" />
            </div>
          </li>
        </TransitionGroup>
        <Button
          class="self-start"
          icon="pi pi-plus"
          severity="secondary"
          size="small"
          variant="outlined"
          :label="t('oidc.add')"
          @click="openForm()"></Button>
      </div>
    </Transition>

    <OidcProviderDlg
      v-model:visible="formVisible"
      :provider="target"
      @saved="refresh" />

    <GlassDialog
      v-model:visible="removeVisible"
      width="30rem"
      :closable="!removing"
      :icon="restores ? 'pi-undo' : 'pi-trash'"
      :subtitle="target?.name"
      :title="restores ? t('oidc.restore') : t('oidc.delete')"
      :tone="restores ? 'accent' : 'danger'">
      <form
        :id="`${uid}-remove`"
        class="flex flex-col gap-4"
        @submit.prevent="remove({ password })">
        <p class="text-ink-muted text-sm">
          {{
            restores
              ? t("oidc.restoreMessage")
              : t("oidc.deleteMessage", { n: target?.linkedUsers ?? 0 })
          }}
        </p>
        <IdentityField
          v-model="password"
          :disabled="removing"
          :input-id="`${uid}-password`"
          @passkey="remove" />
      </form>
      <template #footer>
        <Button
          severity="secondary"
          variant="text"
          :disabled="removing"
          :label="t('common.cancel')"
          @click="removeVisible = false"></Button>
        <Button
          type="submit"
          :disabled="!password"
          :form="`${uid}-remove`"
          :label="restores ? t('oidc.restoreAction') : t('common.delete')"
          :loading="removing"
          :severity="restores ? undefined : 'danger'"></Button>
      </template>
    </GlassDialog>
  </div>
</template>

<style scoped>
.provider {
  display: flex;
  gap: 0.875rem;
  align-items: center;
  padding: 0.75rem 0.875rem;
  border: 1px solid var(--hairline);
  border-radius: 14px;
  background: var(--well);
}
.empty {
  font-size: 0.875rem;
  color: var(--ink-muted);
}
.logo {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 2rem;
  height: 2rem;
}
.logo img {
  max-width: 1.5rem;
  max-height: 1.5rem;
}
</style>
