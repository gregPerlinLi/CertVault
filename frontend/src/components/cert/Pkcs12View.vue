<script setup lang="ts">
import type { CertChainItem, Pkcs12DTO } from "@api/types";

const { result } = defineProps<{ result: Pkcs12DTO }>();

/* Services */
const { t, fmtNumber } = useI18n();

/* Reactive */
const openKey = ref(0);
watch(
  () => result,
  () => (openKey.value = 0)
);

/* Helpers */
const allCerts = computed<CertChainItem[]>(() => [
  ...(result.chain?.chain ?? []),
  ...(result.chain?.unrelated ?? [])
]);
const certByIndex = (i: number | null | undefined) =>
  i === null || i === undefined
    ? undefined
    : allCerts.value.find((c) => c.inputIndex === i);
const certName = (c: CertChainItem | undefined) =>
  c?.details.subject.find((a) => a.key === "CN")?.value ??
  c?.details.subject.map((a) => a.value).join(", ") ??
  "—";
const keySummary = (k: Pkcs12DTO["keys"][number]) =>
  [
    k.details.algorithm,
    k.details.size ? t("x509.pkBits", { n: k.details.size }) : null,
    k.details.curve
  ]
    .filter(Boolean)
    .join(" · ");
</script>

<template>
  <div class="flex flex-col gap-6">
    <!-- Package summary -->
    <section class="flex flex-col gap-3">
      <h3 class="x-heading">{{ t("tools.pfx.summary") }}</h3>
      <div class="gap-2 grid grid-cols-2 sm:grid-cols-4">
        <div class="pfx-stat">
          <span class="text-ink-faint text-xs">{{ t("tools.pfx.certs") }}</span>
          <span class="font-semibold num text-ink text-xl">{{
            fmtNumber(allCerts.length)
          }}</span>
        </div>
        <div class="pfx-stat">
          <span class="text-ink-faint text-xs">{{ t("tools.pfx.keys") }}</span>
          <span class="font-semibold num text-ink text-xl">{{
            fmtNumber(result.keys.length)
          }}</span>
        </div>
        <div class="col-span-2 pfx-stat">
          <span class="text-ink-faint text-xs">{{
            t("tools.pfx.protection")
          }}</span>
          <span class="text-ink text-sm">
            {{
              result.encryption.length
                ? result.encryption.join(" / ")
                : t("tools.pfx.unencrypted")
            }}
          </span>
          <span class="text-ink-faint text-xs">
            <template v-if="result.macAlgorithm">
              {{
                t("tools.pfx.mac", {
                  alg: result.macAlgorithm,
                  n: fmtNumber(result.macIterations ?? 0)
                })
              }}
            </template>
            <template v-else>{{ t("tools.pfx.noMac") }}</template>
          </span>
        </div>
      </div>
      <p
        v-if="result.legacy"
        class="flex gap-2 items-start text-warn text-xs"
        role="note">
        <i class="mt-0.5 pi pi-exclamation-triangle" aria-hidden="true"></i>
        {{ t("tools.pfx.legacy") }}
      </p>
      <p
        v-if="!result.macAlgorithm && !result.encryption.length"
        class="flex gap-2 items-start text-warn text-xs"
        role="note">
        <i class="mt-0.5 pi pi-lock-open" aria-hidden="true"></i>
        {{ t("tools.pfx.unprotected") }}
      </p>
    </section>

    <!-- Private keys -->
    <section v-if="result.keys.length > 0" class="flex flex-col gap-3">
      <h3 class="x-heading">{{ t("tools.pfx.keys") }}</h3>
      <div
        v-for="(k, i) in result.keys"
        :key="i"
        class="pfx-key"
        :data-open="openKey === i || undefined">
        <button
          class="pfx-key-head"
          type="button"
          :aria-controls="`pfx-key-${i}`"
          :aria-expanded="openKey === i"
          @click="openKey = openKey === i ? -1 : i">
          <span class="pfx-key-icon"><i class="pi pi-key"></i></span>
          <span class="flex flex-col min-w-0">
            <span class="font-medium text-ink text-sm truncate">
              {{ k.friendlyName || t("tools.pfx.keyN", { n: i + 1 }) }}
            </span>
            <span class="text-ink-faint text-xs">{{ keySummary(k) }}</span>
          </span>
          <span class="flex flex-wrap gap-1 items-center justify-end ml-auto">
            <StatusPill
              v-if="certByIndex(k.certificateIndex)"
              dot
              tone="success"
              :label="
                t('tools.pfx.pairs', {
                  name: certName(certByIndex(k.certificateIndex))
                })
              " />
            <StatusPill v-else dot tone="warn" :label="t('tools.pfx.noPair')" />
          </span>
          <i
            class="pfx-chevron pi pi-chevron-down text-ink-faint text-xs"
            aria-hidden="true"></i>
        </button>
        <Collapse :id="`pfx-key-${i}`" :open="openKey === i">
          <div class="border-hairline border-t pt-4 px-3 pb-3">
            <PrivkeyDetails :details="k.details" />
          </div>
        </Collapse>
      </div>
    </section>

    <!-- Certificates -->
    <section v-if="result.chain" class="flex flex-col gap-3">
      <h3 class="x-heading">{{ t("tools.pfx.certs") }}</h3>
      <CertChainView :result="result.chain" />
    </section>
  </div>
</template>

<style scoped>
.pfx-stat {
  display: flex;
  flex-direction: column;
  gap: 0.125rem;
  min-width: 0;
  padding: 0.75rem 0.875rem;
  border-radius: 14px;
  background: var(--well);
  border: 1px solid var(--hairline);
}
.pfx-key {
  border-radius: 16px;
  background: var(--well);
  border: 1px solid var(--hairline);
  overflow: hidden;
}
.pfx-key-head {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  width: 100%;
  min-height: 3.25rem;
  padding: 0.625rem 0.75rem;
  text-align: start;
  transition: background-color var(--dur-fast) ease;
}
.pfx-key-head:hover {
  background: color-mix(in srgb, var(--accent-soft), transparent 50%);
}
.pfx-key-head:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: -2px;
}
.pfx-key-icon {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 2rem;
  height: 2rem;
  border-radius: 11px;
  color: var(--warn);
  background: var(--warn-soft);
}
.pfx-chevron {
  flex-shrink: 0;
  transition: transform var(--dur) var(--ease-spring);
}
.pfx-key[data-open] .pfx-chevron {
  transform: rotate(180deg);
}
@media (width < 40rem) {
  .pfx-key-head {
    flex-wrap: wrap;
  }
  .pfx-key-head > span:nth-child(3) {
    order: 3;
    flex-basis: 100%;
    justify-content: flex-start;
    margin-inline-start: 2.75rem;
  }
}
</style>
