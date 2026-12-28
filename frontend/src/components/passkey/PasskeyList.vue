<script setup lang="ts">
// The user's passkeys: add, rename, remove
import type { PasskeyDTO } from "@api/types";
import { deletePasskey } from "@api/user/passkey";
import { forgetCredential } from "@utils/webauthn";
import { useConfirm } from "primevue/useconfirm";

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime } = useI18n();
const { success, error } = useNotify();
const { enabled, available, rpId, passkeys, load, loadInfo } = usePasskeys();

/* Reactive */
const loading = ref(true);
const failed = ref(false);
const addVisible = ref(false);
const renameVisible = ref(false);
const target = ref<PasskeyDTO>();

/* Actions */
const refresh = async () => {
  try {
    await Promise.all([loadInfo(), load()]);
    failed.value = false;
  } catch (err: unknown) {
    failed.value = true;
    error((err as Error).message, t("passkey.loadFailed"));
  }
  loading.value = false;
};
const openRename = (p: PasskeyDTO) => {
  target.value = p;
  renameVisible.value = true;
};
const tryRemove = (p: PasskeyDTO) =>
  confirm.require({
    header: t("passkey.remove"),
    message: t("passkey.removeMessage", { name: p.name }),
    icon: "pi pi-trash",
    modal: true,
    acceptProps: { severity: "danger", label: t("passkey.removeAction") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      try {
        await deletePasskey({ uuid: p.uuid });
        if (rpId.value) {
          forgetCredential(rpId.value, p.credentialId);
        }
        success(t("passkey.removed"));
      } catch (err: unknown) {
        error((err as Error).message, t("passkey.removeFailed"));
      }
      refresh();
    }
  });

/* Hooks */
onMounted(refresh);
</script>

<template>
  <div class="flex flex-col gap-3">
    <Transition mode="out-in" name="fade">
      <div v-if="loading" class="flex flex-col gap-2">
        <Skeleton v-for="i in 2" :key="i" border-radius="14px" height="4rem" />
      </div>
      <div v-else-if="failed">
        <Button
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="outlined"
          :label="t('common.retry')"
          @click="refresh"></Button>
      </div>
      <div v-else class="flex flex-col gap-3">
        <TransitionGroup
          class="flex flex-col gap-2 relative"
          name="list"
          tag="ul">
          <li v-if="!passkeys?.length" key="empty" class="passkey-empty">
            {{ t("passkey.empty") }}
          </li>
          <li v-for="p in passkeys ?? []" :key="p.uuid" class="passkey-row">
            <PasskeyIcon class="shrink-0 text-accent text-xl" />
            <div class="flex-1 min-w-0">
              <div class="flex flex-wrap gap-x-2 gap-y-1 items-center">
                <span class="break-words font-medium min-w-0 text-ink">
                  <Transition mode="out-in" name="swap">
                    <span :key="p.name">{{ p.name }}</span>
                  </Transition>
                </span>
                <StatusPill
                  :label="p.synced ? t('passkey.synced') : t('passkey.device')"
                  :tone="p.synced ? 'accent' : 'muted'" />
              </div>
              <p class="num text-ink-muted text-xs">
                <template v-if="p.provider && p.provider !== p.name">
                  {{ p.provider }} ·
                </template>
                {{ t("passkey.created", { date: fmtDateTime(p.createdAt) }) }} ·
                {{
                  p.lastUsedAt
                    ? t("passkey.lastUsed", { date: fmtDateTime(p.lastUsedAt) })
                    : t("passkey.neverUsed")
                }}
              </p>
            </div>
            <div class="flex shrink-0">
              <OperationButton
                icon="pi-pencil"
                :label="t('passkey.rename')"
                @click="openRename(p)" />
              <OperationButton
                icon="pi-trash"
                severity="danger"
                :label="t('passkey.remove')"
                @click="tryRemove(p)" />
            </div>
          </li>
        </TransitionGroup>
        <Button
          v-if="available"
          class="self-start"
          icon="pi pi-plus"
          size="small"
          :label="t('passkey.add')"
          @click="addVisible = true"></Button>
        <p v-else class="text-ink-muted text-sm">
          {{ enabled ? t("passkey.unsupported") : t("passkey.disabled") }}
        </p>
      </div>
    </Transition>

    <AddPasskeyDlg v-model:visible="addVisible" @added="refresh" />
    <RenamePasskeyDlg
      v-model:visible="renameVisible"
      :passkey="target"
      @saved="refresh" />
  </div>
</template>

<style scoped>
.passkey-row,
.passkey-empty {
  padding: 0.75rem 0.875rem;
  border: 1px solid var(--hairline);
  border-radius: 14px;
  background: var(--well);
}
.passkey-row {
  display: flex;
  gap: 0.875rem;
  align-items: center;
}
.passkey-empty {
  font-size: 0.875rem;
  color: var(--ink-muted);
}
</style>
