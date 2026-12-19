<script setup lang="ts">
import type { PrivkeyDetailDTO } from "@api/types";
import type { MessageKey } from "@/composables/i18n";

const { details } = defineProps<{ details: PrivkeyDetailDTO }>();

/* Services */
const { t } = useI18n();
const { success, warn } = useNotify();

/* Reactive */
const showOid = ref(false);
const revealed = ref(false);
const uid = useId();

/* Helpers */
const tk = (key: string, fallback: string) => {
  const v = t(key as MessageKey);
  return v === key ? fallback : v;
};
/** "0A1B2C" -> "0A 1B 2C" */
const spaced = (hex: string) => hex.match(/.{1,2}/g)?.join(" ") ?? hex;
/** Base64 DER -> PEM text */
const pem = (label: string, b64: string) =>
  `-----BEGIN ${label}-----\n${b64.match(/.{1,64}/g)?.join("\n") ?? b64}\n-----END ${label}-----\n`;
const MASK = "•••• •••• •••• ••••";

/* Computed */
const algorithmName = computed(() =>
  details.algorithm === "EC" ? "ECDSA / ECDH (EC)" : details.algorithm
);
const isRsa = computed(() => details.algorithm === "RSA");

const keyRows = computed(() => {
  const rows: { label: string; value: string; oid?: string | null }[] = [
    {
      label: t("privkey.algorithm"),
      value: algorithmName.value,
      oid: details.oid
    }
  ];
  if (details.size) {
    rows.push({
      label: t("x509.pkSize"),
      value: t("x509.pkBits", { n: details.size })
    });
  }
  if (details.algorithm === "EC") {
    rows.push({
      label: t("x509.pkCurve"),
      value: details.curve ?? t("privkey.explicitCurve"),
      oid: details.curveOid
    });
  }
  rows.push({
    label: t("privkey.structure"),
    value: tk(`privkey.formats.${details.format}`, details.format)
  });
  rows.push({
    label: t("privkey.encoding"),
    value: details.pemType
      ? t("privkey.pemLabel", { label: details.pemType })
      : "DER"
  });
  return rows;
});

const check = computed(() => {
  if (details.consistent === false) {
    return { tone: "danger" as const, label: t("privkey.checkFailed") };
  }
  if (details.consistent === true) {
    return { tone: "success" as const, label: t("privkey.checkPassed") };
  }
  return { tone: "muted" as const, label: t("privkey.checkNone") };
});
const checkHint = computed(() => {
  if (details.consistent === false) {
    return t("privkey.checkFailedHint");
  }
  if (details.consistent === null) {
    return t("privkey.checkNoneHint");
  }
  return isRsa.value ? t("privkey.checkRsaHint") : t("privkey.checkPubHint");
});

const fingerprints = computed(() => [
  {
    label: t("privkey.fpSha256"),
    value: spaced(details.fingerprints.sha256),
    copy: details.fingerprints.sha256
  },
  {
    label: t("privkey.fpPin"),
    value: details.fingerprints.pin,
    copy: details.fingerprints.pin
  },
  {
    label: t("privkey.fpKeyId"),
    value: spaced(details.fingerprints.keyId),
    copy: details.fingerprints.keyId
  }
]);

const pubRows = computed(() => {
  const p = details.publicKey;
  const rows: { label: string; value: string }[] = [];
  if (p.exponent) {
    rows.push({ label: t("x509.pkExponent"), value: p.exponent });
  }
  return rows;
});
const pubBlocks = computed(() => [
  {
    label: details.publicKey.exponent ? t("x509.pkModulus") : t("x509.pkValue"),
    value: spaced(details.publicKey.value),
    copy: details.publicKey.value,
    hex: true
  },
  {
    label: t("privkey.publicPem"),
    value: pem("PUBLIC KEY", details.publicKey.encoded),
    copy: pem("PUBLIC KEY", details.publicKey.encoded),
    hex: false
  }
]);

const paramLabel = (key: string) => {
  if (key === "privateValue") {
    return details.algorithm === "EC"
      ? t("privkey.param.ecPrivate")
      : t("privkey.param.xPrivate");
  }
  return tk(`privkey.param.${key}`, key);
};
const privBlocks = computed(() => [
  ...details.params.map((p) => ({
    label: paramLabel(p.key),
    value: spaced(p.value),
    copy: p.value,
    hex: true
  })),
  {
    label: t("privkey.privatePem"),
    value: pem("PRIVATE KEY", details.encoded),
    copy: pem("PRIVATE KEY", details.encoded),
    hex: false
  }
]);

/* Actions */
const copy = async (v: string) => {
  try {
    await navigator.clipboard.writeText(v);
    success(t("common.copied"));
  } catch {
    warn(t("common.copyFailed"));
  }
};
</script>

<template>
  <div class="flex flex-col gap-6">
    <!-- Summary -->
    <div class="flex flex-wrap gap-2 items-center">
      <span class="key-badge">
        <i class="pi pi-key text-accent" aria-hidden="true"></i>
        {{ details.algorithm }}
        <span v-if="details.size" class="text-ink-muted">
          · {{ t("x509.pkBits", { n: details.size }) }}
        </span>
        <span v-if="details.curve" class="text-ink-muted">
          · {{ details.curve }}
        </span>
      </span>
      <StatusPill tone="accent" :label="details.format" />
      <StatusPill :tone="check.tone" :label="check.label" dot />
    </div>

    <!-- Key -->
    <section :aria-labelledby="`${uid}-key`">
      <div class="flex gap-3 items-center justify-between mb-2">
        <h3 :id="`${uid}-key`" class="mb-0! x-heading">
          {{ t("privkey.sections.key") }}
        </h3>
        <label
          class="cursor-pointer flex gap-2 items-center text-ink-muted text-xs"
          :for="`${uid}-oid`">
          {{ t("x509.showOid") }}
          <ToggleSwitch v-model="showOid" :input-id="`${uid}-oid`" />
        </label>
      </div>
      <dl class="divide-hairline divide-y">
        <div v-for="row in keyRows" :key="row.label" class="x-row">
          <dt>{{ row.label }}</dt>
          <dd class="break-words text-ink">
            {{ row.value }}
            <Transition name="swap">
              <span v-if="showOid && row.oid" class="x-oid">{{ row.oid }}</span>
            </Transition>
          </dd>
        </div>
        <div class="x-row">
          <dt>{{ t("privkey.embeddedPublic") }}</dt>
          <dd class="text-ink">
            {{ details.publicKeyEmbedded ? t("x509.yes") : t("x509.no") }}
          </dd>
        </div>
        <div class="x-row">
          <dt>{{ t("privkey.check") }}</dt>
          <dd class="flex flex-col gap-1 items-start">
            <StatusPill :tone="check.tone" :label="check.label" dot />
            <span class="text-ink-muted text-xs/5">{{ checkHint }}</span>
          </dd>
        </div>
      </dl>
    </section>

    <!-- Fingerprints -->
    <section :aria-labelledby="`${uid}-fp`">
      <h3 :id="`${uid}-fp`" class="x-heading">
        {{ t("privkey.sections.fingerprints") }}
      </h3>
      <dl class="divide-hairline divide-y">
        <div v-for="fp in fingerprints" :key="fp.label" class="x-row">
          <dt>{{ fp.label }}</dt>
          <dd class="flex gap-1 items-start">
            <span class="break-all flex-1 font-code text-ink text-xs/5">
              {{ fp.value }}
            </span>
            <Button
              class="h-7 shrink-0 w-7"
              icon="pi pi-copy"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="`${t('common.copy')}: ${fp.label}`"
              @click="copy(fp.copy)"></Button>
          </dd>
        </div>
      </dl>
      <p class="mt-1.5 text-ink-faint text-xs/5">
        {{ t("privkey.fpHint") }}
      </p>
    </section>

    <!-- Public key -->
    <section :aria-labelledby="`${uid}-pub`">
      <h3 :id="`${uid}-pub`" class="x-heading">
        {{ t("privkey.sections.publicKey") }}
      </h3>
      <dl class="divide-hairline divide-y">
        <div v-for="row in pubRows" :key="row.label" class="x-row">
          <dt>{{ row.label }}</dt>
          <dd class="break-all text-ink">{{ row.value }}</dd>
        </div>
        <div
          v-for="block in pubBlocks"
          :key="block.label"
          class="flex flex-col gap-1.5 py-2.5">
          <dt class="flex items-center justify-between text-ink-muted text-sm">
            {{ block.label }}
            <Button
              class="h-7 w-7"
              icon="pi pi-copy"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="`${t('common.copy')}: ${block.label}`"
              @click="copy(block.copy)"></Button>
          </dt>
          <dd>
            <pre
              class="font-code max-h-32 overflow-y-auto px-3 py-2 text-ink text-xs whitespace-pre-wrap well"
              :class="block.hex ? 'break-words' : 'break-all'"
              tabindex="0"
              :aria-label="block.label"
              >{{ block.value }}</pre>
          </dd>
        </div>
      </dl>
    </section>

    <!-- Private key -->
    <section :aria-labelledby="`${uid}-priv`">
      <div class="flex gap-3 items-center justify-between mb-2">
        <h3 :id="`${uid}-priv`" class="mb-0! x-heading">
          {{ t("privkey.sections.privateKey") }}
        </h3>
        <SwapButton
          size="small"
          severity="secondary"
          variant="text"
          :icon="revealed ? 'pi pi-eye-slash' : 'pi pi-eye'"
          :label="revealed ? t('privkey.hide') : t('privkey.reveal')"
          :aria-expanded="revealed"
          :aria-controls="`${uid}-priv-list`"
          @click="revealed = !revealed" />
      </div>
      <p class="flex gap-2 items-start mb-1 private-note text-xs/5">
        <i class="mt-0.5 pi pi-shield text-[0.75rem]" aria-hidden="true"></i>
        {{ t("privkey.sensitive") }}
      </p>
      <dl :id="`${uid}-priv-list`" class="divide-hairline divide-y">
        <div
          v-for="block in privBlocks"
          :key="block.label"
          class="flex flex-col gap-1.5 py-2.5">
          <dt class="flex items-center justify-between text-ink-muted text-sm">
            {{ block.label }}
            <Button
              class="h-7 w-7"
              icon="pi pi-copy"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="`${t('common.copy')}: ${block.label}`"
              @click="copy(block.copy)"></Button>
          </dt>
          <dd>
            <Transition mode="out-in" name="swap">
              <pre
                v-if="revealed"
                key="value"
                class="font-code max-h-32 overflow-y-auto px-3 py-2 text-ink text-xs whitespace-pre-wrap well"
                :class="block.hex ? 'break-words' : 'break-all'"
                tabindex="0"
                :aria-label="block.label"
                >{{ block.value }}</pre>
              <p
                v-else
                key="mask"
                class="font-code px-3 py-2 select-none text-ink-faint text-xs well">
                <span aria-hidden="true">{{ MASK }}</span>
                <span class="sr-only">{{ t("privkey.hiddenValue") }}</span>
              </p>
            </Transition>
          </dd>
        </div>
      </dl>
    </section>
  </div>
</template>

<style scoped>
.key-badge {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.375rem;
  padding: 0.25rem 0.75rem;
  border: 1px solid var(--hairline);
  border-radius: 999px;
  background: var(--well);
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--ink);
}
.private-note {
  color: var(--warn);
}
</style>
