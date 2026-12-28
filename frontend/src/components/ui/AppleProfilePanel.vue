<script setup lang="ts">
// Install a CA on iPhone, iPad and Mac: a QR code to the public profile, a download link, and the trust steps
import { encode } from "uqr";

const { caUuid } = defineProps<{ caUuid: string }>();

/* Services */
const { t } = useI18n();
const { warn } = useNotify();

/* Computed */
const path = computed(() => `/pki/ca/${caUuid}.mobileconfig`);
/** Absolute, so it opens from another device */
const url = computed(() => new URL(path.value, window.location.origin).href);
/** QR modules as one SVG path: crisp at any size, no canvas */
const qr = computed(() => {
  const { size, data } = encode(url.value, { ecc: "M", border: 2 });
  let d = "";
  data.forEach((row, y) =>
    row.forEach((on, x) => {
      if (on) {
        d += `M${x} ${y}h1v1h-1z`;
      }
    })
  );
  return { size, d };
});
const copied = ref(false);

/* Actions */
const copy = async () => {
  try {
    await navigator.clipboard.writeText(url.value);
    copied.value = true;
    setTimeout(() => (copied.value = false), 1600);
  } catch {
    copied.value = false;
    warn(t("common.copyFailed"));
  }
};
</script>

<template>
  <div class="apple-panel">
    <figure class="qr">
      <svg
        role="img"
        shape-rendering="crispEdges"
        :aria-label="t('appleProfile.qrLabel')"
        :viewBox="`0 0 ${qr.size} ${qr.size}`">
        <rect fill="#fff" :height="qr.size" :width="qr.size" />
        <path fill="#000" :d="qr.d" />
      </svg>
      <figcaption class="text-center text-ink-faint text-xs">
        {{ t("appleProfile.scan") }}
      </figcaption>
    </figure>
    <div class="flex flex-col gap-3 min-w-0">
      <ol class="steps">
        <li>{{ t("appleProfile.step1") }}</li>
        <li>{{ t("appleProfile.step2") }}</li>
        <li>
          {{ t("appleProfile.step3") }}
          <span class="font-medium text-ink">{{
            t("appleProfile.trustPath")
          }}</span>
        </li>
      </ol>
      <div class="flex flex-wrap gap-2">
        <a class="p-button p-button-sm" download :href="path">
          <i class="pi pi-download" aria-hidden="true"></i>
          <span>{{ t("appleProfile.download") }}</span>
        </a>
        <SwapButton
          size="small"
          severity="secondary"
          variant="outlined"
          :icon="copied ? 'pi pi-check' : 'pi pi-copy'"
          :label="copied ? t('appleProfile.copied') : t('appleProfile.copy')"
          @click="copy" />
      </div>
      <p class="text-ink-faint text-xs">{{ t("appleProfile.note") }}</p>
    </div>
  </div>
</template>

<style scoped>
.apple-panel {
  display: grid;
  grid-template-columns: 9rem 1fr;
  gap: 1rem;
  align-items: start;
  padding: 0.875rem;
  border-radius: 16px;
  background: var(--well);
  border: 1px solid var(--hairline);
}
/* On a phone the profile is opened right here: the QR code would only point back at this device */
@media (max-width: 40rem) {
  .apple-panel {
    grid-template-columns: 1fr;
  }
  .qr {
    display: none;
  }
}
.qr {
  display: flex;
  flex-direction: column;
  gap: 0.375rem;
  margin: 0;
}
.qr svg {
  width: 100%;
  height: auto;
  border-radius: 10px;
}
.steps {
  margin: 0;
  padding-left: 1.25rem;
  list-style: decimal;
  font-size: 0.8125rem;
  line-height: 1.5;
  color: var(--ink-muted);
}
.steps li + li {
  margin-top: 0.25rem;
}
</style>
