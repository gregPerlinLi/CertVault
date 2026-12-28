<script setup lang="ts">
import type { CaInfoDTO, CertChainDTO, CertInfoDTO } from "@api/types";
import { analyzeCertChain } from "@api/user/cert";
import { getCaCert } from "@api/user/cert/ca";
import { getSslCert } from "@api/user/cert/ssl";
import {
  certPhase,
  daysLeft,
  lifeLeft,
  revocationReasonKey
} from "@utils/cert";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { variant, data } = defineProps<{
  variant: "ca" | "ssl";
  data?: CaInfoDTO | CertInfoDTO;
}>();

/* Stores */
const { username, isAdmin, isSuperadmin } = useUserStore();

/* Services */
const { t, fmtDateTime } = useI18n();
const { error } = useNotify();
const { isActive, getSignal, reset, cancel } = useAsyncGuard();

/* Reactive */
const tab = ref("0");
/** The certificate with the CAs above it, completed by the server */
const details = ref<CertChainDTO>();
const canRetry = ref(false);

/* Computed */
const getCertFn = computed(() => (variant === "ca" ? getCaCert : getSslCert));
const phase = computed(() => (data ? certPhase(data) : "live"));
const used = computed(() =>
  data ? Math.round((1 - lifeLeft(data)) * 100) : 0
);
const left = computed(() => (data ? daysLeft(data) : 0));
const caData = computed(() =>
  variant === "ca" ? (data as CaInfoDTO | undefined) : undefined
);
/** Owners and superadmins manage the certificates of a CA */
const showCertificates = computed(
  () =>
    !!caData.value &&
    (isSuperadmin.value ||
      (isAdmin.value && caData.value.owner === username.value))
);
const basicRows = computed(() => {
  if (!data) {
    return [];
  }
  return [
    { label: t("info.owner"), value: data.owner },
    variant === "ssl"
      ? {
          label: t("info.caUuid"),
          value: (data as CertInfoDTO).caUuid,
          mono: true
        }
      : {
          label: t("info.parentCa"),
          value:
            (data as CaInfoDTO).parentCa ??
            ((data as CaInfoDTO).externalIssuer
              ? t("info.externalIssuer")
              : t("info.selfSigned")),
          mono: (data as CaInfoDTO).parentCa !== null
        },
    { label: t("info.uuid"), value: data.uuid, mono: true },
    { label: t("info.algorithm"), value: data.algorithm },
    { label: t("info.keySize"), value: String(data.keySize) },
    { label: t("info.notBefore"), value: fmtDateTime(data.notBefore) },
    { label: t("info.notAfter"), value: fmtDateTime(data.notAfter) },
    ...(data.revokedAt
      ? [
          {
            label: t("cert.status.revoked"),
            value:
              fmtDateTime(data.revokedAt) +
              " · " +
              t(revocationReasonKey(data.revocationReason))
          }
        ]
      : [])
  ];
});

/* Actions */
const fetchDetails = async () => {
  if (data === undefined) {
    return;
  }

  details.value = undefined;
  canRetry.value = false;

  try {
    const cert = await getCertFn.value({
      uuid: data!.uuid,
      abort: { signal: getSignal() }
    });
    if (!isActive.value) {
      return;
    }

    const result = await analyzeCertChain({
      chain: cert,
      abort: { signal: getSignal() }
    });
    if (!isActive.value) {
      return;
    }

    details.value = result;
  } catch (err: unknown) {
    if (isActive.value) {
      canRetry.value = true;
      error((err as Error).message, t("info.failed"));
    }
  }
};

/* Watch */
watch(visible, (newValue) => {
  if (newValue) {
    tab.value = "0";
    reset();
    fetchDetails();
  } else {
    cancel();
    details.value = undefined;
    canRetry.value = false;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    width="54rem"
    :icon="variant === 'ca' ? 'pi-building-columns' : 'pi-verified'"
    :subtitle="variant === 'ca' ? t('info.titleCa') : t('info.titleSsl')"
    :title="data?.comment ?? ''">
    <div v-if="data" class="flex flex-col gap-4">
      <!-- Lifetime bar -->
      <div class="flex flex-col gap-2 px-4 py-3 well">
        <div class="flex flex-wrap gap-2 items-center">
          <StatusPill
            v-if="caData && !caData.available"
            tone="danger"
            :label="t('cert.status.disabled')" />
          <StatusPill
            v-if="caData?.externalIssuer"
            tone="muted"
            :label="t('cert.status.external')" />
          <StatusPill
            v-else-if="caData && caData.parentCa === null"
            tone="accent"
            :label="t('cert.status.root')" />
          <StatusPill
            v-if="caData && !caData.allowSubCa"
            tone="muted"
            :label="t('cert.status.leaf')" />
          <StatusPill
            v-if="data.revokedAt"
            tone="danger"
            dot
            :label="t('cert.status.revoked')" />
          <StatusPill
            v-else-if="phase === 'pending'"
            tone="muted"
            dot
            :label="t('cert.status.notYet')" />
          <StatusPill
            v-else-if="phase === 'expired'"
            tone="danger"
            dot
            :label="t('cert.status.expired')" />
          <StatusPill
            v-else-if="phase === 'expiring'"
            tone="warn"
            dot
            :label="t('cert.status.expiring')" />
          <StatusPill
            v-else
            tone="success"
            dot
            :label="t('cert.status.active')" />
          <span
            v-if="phase === 'live' || phase === 'expiring'"
            class="ml-auto num text-ink-muted text-xs">
            {{ t("dashboard.sky.remaining", { n: left }) }}
          </span>
        </div>
        <div
          class="life-track"
          role="meter"
          aria-valuemin="0"
          aria-valuemax="100"
          :aria-valuenow="used"
          :aria-label="t('info.lifetime')">
          <span
            class="life-fill"
            :data-phase="phase"
            :style="{ transform: `scaleX(${used / 100})` }"></span>
        </div>
      </div>

      <Tabs v-model:value="tab" lazy>
        <TabList>
          <Tab value="0">{{ t("info.basic") }}</Tab>
          <Tab value="1">{{ t("info.detailed") }}</Tab>
          <Tab v-if="showCertificates" value="2">{{
            t("cross.certificates")
          }}</Tab>
        </TabList>
        <TabPanels class="px-0! pb-0!">
          <TabPanel value="0">
            <dl class="divide-hairline divide-y">
              <div
                v-for="row in basicRows"
                :key="row.label"
                class="gap-1 grid grid-cols-1 py-2.5 sm:gap-4 sm:grid-cols-[9rem_1fr]">
                <dt class="text-ink-muted text-sm">{{ row.label }}</dt>
                <dd
                  class="break-all text-ink text-sm"
                  :class="{ 'font-code': row.mono, num: !row.mono }">
                  {{ row.value }}
                </dd>
              </div>
            </dl>
            <a
              v-if="caData"
              class="crl-link"
              download
              :href="`/pki/crl/${caData.uuid}.crl`"
              :title="t('revoke.crlHint')">
              <i class="pi pi-download" aria-hidden="true"></i>
              {{ t("revoke.crl") }}
            </a>
          </TabPanel>
          <TabPanel value="1">
            <Transition mode="out-in" name="fade">
              <div
                v-if="details === undefined && canRetry"
                key="failed"
                class="flex flex-col gap-3 items-center py-10 text-ink-muted text-sm">
                <i class="pi pi-exclamation-circle text-danger text-xl"></i>
                {{ t("info.failed") }}
                <Button
                  icon="pi pi-refresh"
                  severity="secondary"
                  size="small"
                  variant="outlined"
                  :label="t('common.retry')"
                  @click="fetchDetails"></Button>
              </div>
              <!-- Shaped like the details, so the dialog does not jump when they arrive -->
              <div
                v-else-if="details === undefined"
                key="loading"
                class="flex flex-col gap-4 py-2"
                role="status"
                :aria-label="t('info.loading')">
                <div v-for="n in 3" :key="n" class="flex flex-col gap-2">
                  <Skeleton height="0.75rem" width="30%" />
                  <Skeleton height="2.25rem" />
                  <Skeleton height="2.25rem" width="85%" />
                </div>
              </div>
              <CertChainView v-else key="details" :result="details" stored />
            </Transition>
          </TabPanel>
          <TabPanel v-if="caData && showCertificates" value="2">
            <CaCertificates
              v-if="tab === '2'"
              :key="caData.uuid"
              :ca="caData" />
          </TabPanel>
        </TabPanels>
      </Tabs>
    </div>
  </GlassDialog>
</template>

<style scoped>
.crl-link {
  display: inline-flex;
  gap: 0.5rem;
  align-items: center;
  margin-top: 0.75rem;
  font-size: 0.875rem;
  color: var(--accent);
  border-radius: 6px;
}
.crl-link:hover {
  text-decoration: underline;
}
.crl-link:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.life-track {
  height: 6px;
  border-radius: 999px;
  background: var(--hairline);
  overflow: hidden;
}
.life-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--accent);
  transform-origin: left;
  transition: transform var(--dur-slow) var(--ease-out);
}
.life-fill[data-phase="expiring"] {
  background: var(--warn);
}
.life-fill[data-phase="expired"] {
  background: var(--danger);
}
.life-fill[data-phase="pending"] {
  background: var(--star-dead);
}
</style>
