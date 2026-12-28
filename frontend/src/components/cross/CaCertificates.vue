<script setup lang="ts">
// Every certificate of a CA: its own, earlier versions, cross certificates it got and those it signed for others
import type {
  CaCertificatesDTO,
  CaCertInfoDTO,
  CaInfoDTO,
  RevocationReason
} from "@api/types";
import {
  getCaCertificates,
  publishCaCertificate,
  revokeCaCertificate
} from "@api/admin/cert/cross";
import { certPhase, revocationReasonKey } from "@utils/cert";
import { b64ToU8Arr, saveFile } from "@utils/index";
import type { MessageKey } from "@/composables/i18n";

// Properties
const { ca } = defineProps<{ ca: CaInfoDTO }>();

/* Services */
const { t, fmtDate } = useI18n();
const { success, error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();
const { username } = useUserStore();

/* Reactive */
const data = ref<CaCertificatesDTO | null>(null);
const failed = ref(false);
const busyRow = ref<string | null>(null);
const signing = ref(false);
/** The certificate whose revocation is being confirmed */
const revoking = ref<string | null>(null);
const reason = ref<RevocationReason>(4);

/* Computed */
const sections = computed(() =>
  data.value
    ? [
        { id: "own" as const, rows: data.value.certificates },
        { id: "signed" as const, rows: data.value.signed }
      ].filter((s) => s.rows.length > 0)
    : []
);
const reasons = computed(() =>
  (ca.parentCa === null
    ? ([0, 2, 3, 4, 5, 9] as const)
    : ([0, 3, 4, 5, 9] as const)
  ).map((value) => ({ value, label: t(revocationReasonKey(value)) }))
);
const subject = computed(() => ({
  uuid: ca.uuid,
  comment: ca.comment,
  owner: ca.owner,
  algorithm: ca.algorithm,
  notBefore: ca.notBefore,
  notAfter: ca.notAfter,
  root: ca.parentCa === null,
  allowSubCa: ca.allowSubCa ?? false,
  available: ca.available,
  mine: ca.owner === username.value
}));
const hasBundle = computed(() =>
  data.value?.certificates.some(
    (c) =>
      certPhase(c) !== "expired" &&
      !c.revokedAt &&
      (c.kind === "CROSS" ? c.published : c.current && c.kind !== "SELF")
  )
);

/* Helpers */
const status = (c: CaCertInfoDTO) => {
  const phase = certPhase(c);
  return c.revokedAt
    ? { tone: "danger" as const, label: t("cert.status.revoked") }
    : phase === "expired"
      ? { tone: "danger" as const, label: t("cert.status.expired") }
      : c.kind === "CROSS" && !c.published
        ? { tone: "muted" as const, label: t("cross.unpublished") }
        : c.kind !== "CROSS" && !c.current
          ? { tone: "muted" as const, label: t("cross.replaced") }
          : phase === "expiring"
            ? { tone: "warn" as const, label: t("cert.status.expiring") }
            : { tone: "success" as const, label: t("cert.status.active") };
};
const title = (c: CaCertInfoDTO, section: "own" | "signed") =>
  section === "signed"
    ? t("cross.signedFor", { name: c.caName ?? c.caUuid })
    : c.kind === "SELF"
      ? t("cross.kinds.SELF")
      : c.kind === "EXTERNAL"
        ? t("cross.kinds.EXTERNAL")
        : t(`cross.kinds.${c.kind}` as MessageKey, {
            name: c.issuerName ?? c.issuerUuid ?? ""
          });
const usable = (c: CaCertInfoDTO) =>
  c.kind === "CROSS" && !c.revokedAt && certPhase(c) !== "expired";

/* Actions */
const refresh = async () => {
  failed.value = false;
  try {
    const res = await getCaCertificates({
      uuid: ca.uuid,
      abort: { signal: getSignal() }
    });
    if (isActive.value) {
      data.value = res;
    }
  } catch {
    if (isActive.value) {
      failed.value = true;
    }
  }
};
const download = (c: CaCertInfoDTO) =>
  saveFile(
    `${c.caUuid}-${c.serial.slice(0, 8)}.pem`,
    new Blob([new TextDecoder().decode(b64ToU8Arr(c.cert))], {
      type: "application/x-pem-file"
    })
  );
const act = async (
  c: CaCertInfoDTO,
  fn: () => Promise<unknown>,
  ok: string
) => {
  busyRow.value = c.uuid;
  try {
    await fn();
    success(ok);
    revoking.value = null;
    await refresh();
  } catch (err: unknown) {
    error((err as Error).message, t("cross.failed"));
  }
  busyRow.value = null;
};
const togglePublished = (c: CaCertInfoDTO) =>
  act(
    c,
    () =>
      publishCaCertificate({
        caUuid: c.caUuid,
        uuid: c.uuid,
        published: !c.published
      }),
    c.published ? t("cross.unpublishDone") : t("cross.publishDone")
  );
const revoke = (c: CaCertInfoDTO) =>
  act(
    c,
    () =>
      revokeCaCertificate({
        caUuid: c.caUuid,
        uuid: c.uuid,
        reason: reason.value
      }),
    t("cross.revokeDone")
  );
const askRevoke = (c: CaCertInfoDTO) => {
  reason.value = 4;
  revoking.value = revoking.value === c.uuid ? null : c.uuid;
};

onMounted(refresh);
</script>

<template>
  <div class="flex flex-col gap-4">
    <Transition mode="out-in" name="fade">
      <div v-if="failed" class="flex flex-col gap-3 items-center py-8">
        <p class="text-ink-muted text-sm">{{ t("cross.loadFailed") }}</p>
        <Button
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="outlined"
          :label="t('common.retry')"
          @click="refresh"></Button>
      </div>
      <div
        v-else-if="!data"
        class="flex flex-col gap-2"
        role="status"
        :aria-label="t('info.loading')">
        <Skeleton
          v-for="i in 3"
          :key="i"
          height="3.5rem"
          border-radius="14px" />
      </div>
      <div v-else class="flex flex-col gap-4">
        <section
          v-for="s in sections"
          :key="s.id"
          class="flex flex-col gap-2"
          :aria-label="t(`cross.sections.${s.id}`)">
          <h3 class="font-semibold text-ink text-sm">
            {{ t(`cross.sections.${s.id}`) }}
          </h3>
          <ul class="flex flex-col gap-2">
            <li
              v-for="(c, i) in s.rows"
              :key="c.uuid"
              class="cert reveal well"
              :style="{ '--i': Math.min(i, 8) * 0.4 }">
              <div class="flex gap-3 items-center">
                <div class="flex flex-col gap-0.5 grow min-w-0">
                  <p class="font-medium text-ink text-sm truncate">
                    {{ title(c, s.id) }}
                  </p>
                  <p class="num text-ink-faint text-xs">
                    {{ fmtDate(c.notBefore) }} – {{ fmtDate(c.notAfter) }}
                  </p>
                </div>
                <Transition mode="out-in" name="swap">
                  <StatusPill
                    :key="status(c).label"
                    class="shrink-0"
                    dot
                    :label="status(c).label"
                    :tone="status(c).tone" />
                </Transition>
                <div class="flex shrink-0">
                  <OperationButton
                    icon="pi-download"
                    :label="t('cross.download')"
                    @click="download(c)" />
                  <template v-if="usable(c)">
                    <OperationButton
                      :icon="c.published ? 'pi-eye-slash' : 'pi-eye'"
                      :label="
                        c.published ? t('cross.unpublish') : t('cross.publish')
                      "
                      :loading="busyRow === c.uuid && revoking !== c.uuid"
                      @click="togglePublished(c)" />
                    <OperationButton
                      icon="pi-ban"
                      severity="danger"
                      :label="t('cert.op.revoke')"
                      @click="askRevoke(c)" />
                  </template>
                </div>
              </div>
              <Collapse :open="revoking === c.uuid">
                <div class="flex flex-col gap-2 pt-3">
                  <p class="text-ink-muted text-xs">
                    {{ t("cross.revokeHint") }}
                  </p>
                  <div class="flex flex-wrap gap-2 items-center">
                    <Select
                      v-model="reason"
                      class="grow"
                      option-label="label"
                      option-value="value"
                      size="small"
                      :aria-label="t('revoke.reason')"
                      :options="reasons" />
                    <Button
                      severity="danger"
                      size="small"
                      :label="t('revoke.submit')"
                      :loading="busyRow === c.uuid"
                      @click="revoke(c)"></Button>
                  </div>
                </div>
              </Collapse>
            </li>
          </ul>
        </section>
        <div class="flex flex-wrap gap-3 items-center justify-between">
          <a
            v-if="hasBundle"
            class="bundle"
            download
            :href="`/pki/ca/${ca.uuid}.p7c`"
            :title="t('cross.bundleHint')">
            <i class="pi pi-download" aria-hidden="true"></i>
            {{ t("cross.bundle") }}
          </a>
          <Button
            class="ml-auto"
            icon="pi pi-arrow-right-arrow-left"
            size="small"
            variant="outlined"
            :label="t('cross.new')"
            @click="signing = true"></Button>
        </div>
      </div>
    </Transition>
  </div>
  <CrossSignDlg
    v-model:visible="signing"
    :subject="subject"
    @success="refresh" />
</template>

<style scoped>
.cert {
  padding: 0.625rem 0.625rem 0.625rem 0.875rem;
}
.bundle {
  display: inline-flex;
  gap: 0.5rem;
  align-items: center;
  font-size: 0.875rem;
  color: var(--accent);
  border-radius: 6px;
}
.bundle:hover {
  text-decoration: underline;
}
.bundle:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
@media (max-width: 639px) {
  .cert > div:first-child {
    flex-wrap: wrap;
  }
  .cert > div:first-child > div:first-child {
    flex-basis: 100%;
  }
}
</style>
