<script setup lang="ts">
import type { CaInfoDTO, CertDetailDTO, CertInfoDTO } from "@api/types";
import { analyzeCert } from "@api/user/cert";
import { getCaCert } from "@api/user/cert/ca";
import { getSslCert } from "@api/user/cert/ssl";
import { certPhase, daysLeft, lifeLeft } from "@utils/cert";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { variant, data } = defineProps<{
  variant: "ca" | "ssl";
  data?: CaInfoDTO | CertInfoDTO;
}>();

/* Services */
const { t, fmtDateTime } = useI18n();
const { success, warn, error } = useNotify();
const { isActive, getSignal, reset, cancel } = useAsyncGuard();

/* Reactive */
const tab = ref("0");
const details = ref<CertDetailDTO>();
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
          value: (data as CaInfoDTO).parentCa ?? t("info.selfSigned"),
          mono: (data as CaInfoDTO).parentCa !== null
        },
    { label: t("info.uuid"), value: data.uuid, mono: true },
    { label: t("info.algorithm"), value: data.algorithm },
    { label: t("info.keySize"), value: String(data.keySize) },
    { label: t("info.notBefore"), value: fmtDateTime(data.notBefore) },
    { label: t("info.notAfter"), value: fmtDateTime(data.notAfter) }
  ];
});
const detailRows = computed(() => {
  const d = details.value;
  if (!d) {
    return [];
  }
  const rows: { label: string; value: string; long?: boolean }[] = [
    { label: t("info.subject"), value: d.subject },
    { label: t("info.issuer"), value: d.issuer },
    { label: t("info.serial"), value: d.serialNumber }
  ];
  if (d.publicKey.modulus) {
    rows.push({
      label: t("info.modulus"),
      value: d.publicKey.modulus,
      long: true
    });
  }
  if (d.publicKey.publicExponent) {
    rows.push({ label: t("info.exponent"), value: d.publicKey.publicExponent });
  }
  if (d.publicKey.q) {
    rows.push({
      label: t("info.eccQ"),
      value: `X: ${d.publicKey.q.x}\nY: ${d.publicKey.q.y}\nCoordinate System: ${d.publicKey.q.coordinateSystem}`,
      long: true
    });
  }
  if (d.publicKey.w) {
    rows.push({
      label: t("info.eccW"),
      value: `Affine X: ${d.publicKey.w.affineX}\nAffine Y: ${d.publicKey.w.affineY}`,
      long: true
    });
  }
  if (d.publicKey.point) {
    rows.push({
      label: t("info.edPoint"),
      value: `Y: ${d.publicKey.point.y}\nX Odd: ${d.publicKey.point.xodd}`,
      long: true
    });
  }
  rows.push(
    { label: t("info.encoded"), value: d.publicKey.encoded, long: true },
    { label: t("info.format"), value: d.publicKey.format },
    { label: t("info.params"), value: d.publicKey.params ?? "null" },
    {
      label: t("info.extensions"),
      value: JSON.stringify(d.extensions, undefined, 2),
      long: true
    }
  );
  return rows;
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

    const result = await analyzeCert({
      cert: cert,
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
const copy = async (v: string) => {
  try {
    await navigator.clipboard.writeText(v);
    success(t("common.copied"));
  } catch {
    warn(t("common.copyFailed"));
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
    width="40rem"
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
            v-if="caData && caData.parentCa === null"
            tone="accent"
            :label="t('cert.status.root')" />
          <StatusPill
            v-if="caData && !caData.allowSubCa"
            tone="muted"
            :label="t('cert.status.leaf')" />
          <StatusPill
            v-if="phase === 'pending'"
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

      <Tabs v-model:value="tab">
        <TabList>
          <Tab value="0">{{ t("info.basic") }}</Tab>
          <Tab value="1">{{ t("info.detailed") }}</Tab>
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
          </TabPanel>
          <TabPanel value="1">
            <div
              v-if="details === undefined"
              class="flex flex-col gap-3 items-center py-10 text-ink-muted text-sm">
              <template v-if="canRetry">
                <i class="pi pi-exclamation-circle text-danger text-xl"></i>
                {{ t("info.failed") }}
                <Button
                  icon="pi pi-refresh"
                  severity="secondary"
                  size="small"
                  variant="outlined"
                  :label="t('common.retry')"
                  @click="fetchDetails"></Button>
              </template>
              <template v-else>
                <i class="pi pi-spin pi-spinner text-accent text-xl"></i>
                {{ t("info.loading") }}
              </template>
            </div>
            <dl v-else class="divide-hairline divide-y">
              <div
                v-for="row in detailRows"
                :key="row.label"
                class="flex flex-col gap-1.5 py-2.5">
                <dt
                  class="flex items-center justify-between text-ink-muted text-sm">
                  {{ row.label }}
                  <Button
                    v-if="row.long"
                    class="h-7 w-7"
                    icon="pi pi-copy"
                    severity="secondary"
                    size="small"
                    variant="text"
                    rounded
                    :aria-label="`${t('common.copy')}: ${row.label}`"
                    @click="copy(row.value)"></Button>
                </dt>
                <dd>
                  <pre
                    class="break-all font-code text-ink text-xs whitespace-pre-wrap"
                    :class="
                      row.long ? 'max-h-48 overflow-y-auto px-3 py-2 well' : ''
                    "
                    >{{ row.value }}</pre
                  >
                </dd>
              </div>
            </dl>
          </TabPanel>
        </TabPanels>
      </Tabs>
    </div>
  </GlassDialog>
</template>

<style scoped>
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
