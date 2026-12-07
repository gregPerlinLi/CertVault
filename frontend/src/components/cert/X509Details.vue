<script setup lang="ts">
import type {
  CertDetailDTO,
  X509Extension,
  X509ExtensionValue,
  X509NameAttribute
} from "@api/types";
import type { MessageKey } from "@/composables/i18n";

const { details } = defineProps<{ details: CertDetailDTO }>();

/* Services */
const { t, fmtDateTime } = useI18n();
const { success, warn } = useNotify();

/* Reactive */
const showOid = ref(false);
const oidSwitchId = useId();

/* Helpers */
/** Translate a dynamic key, falling back when the dictionary has no entry */
const tk = (key: string, fallback: string) => {
  const v = t(key as MessageKey);
  return v === key ? fallback : v;
};
/** "0A1B2C" -> "0A 1B 2C" */
const spaced = (hex: string) => hex.match(/.{1,2}/g)?.join(" ") ?? hex;

const attrLabel = (a: X509NameAttribute) =>
  a.key
    ? tk(`x509.attr.${a.key}`, a.key)
    : t("x509.unknownAttr", { oid: a.oid });

const extName = (e: X509Extension) =>
  e.key ? tk(`x509.ext.${e.key}`, e.key) : t("x509.unknownExt");

/** Values rendered as a plain list (no per-value label) */
const LIST_KINDS = new Set(["keyUsage", "eku"]);
const isList = (e: X509Extension) =>
  e.values.length > 0 && e.values.every((v) => LIST_KINDS.has(v.kind));

const HEX_KINDS = new Set(["keyId", "serial", "hex"]);
const isHex = (v: X509ExtensionValue) => HEX_KINDS.has(v.kind);

/** Literal values (names, addresses, identifiers): monospace + copy */
const MONO_KINDS = new Set([
  "dns",
  "ip",
  "email",
  "uri",
  "dirName",
  "rid",
  "otherName",
  "keyId",
  "serial",
  "hex",
  "ocsp",
  "caIssuers",
  "access",
  "cps",
  "permitted",
  "excluded"
]);
const isMono = (v: X509ExtensionValue) =>
  MONO_KINDS.has(v.kind) || unnamedValue(v);
/** Copy the raw value: hex without spaces, unnamed OIDs as-is */
const copyText = (v: X509ExtensionValue) =>
  unnamedValue(v) ? (v.oid ?? "") : (v.value ?? "");

const kindLabel = (v: X509ExtensionValue) => tk(`x509.kind.${v.kind}`, v.kind);

const valueText = (v: X509ExtensionValue): string => {
  switch (v.kind) {
    case "keyUsage":
      return tk(`x509.keyUsage.${v.value}`, v.value ?? "");
    case "eku":
      return v.value ? tk(`x509.eku.${v.value}`, v.value) : (v.oid ?? "");
    case "policy":
      return v.value ? tk(`x509.policy.${v.value}`, v.value) : (v.oid ?? "");
    case "ca":
      return v.value === "true" ? t("x509.yes") : t("x509.no");
    case "pathLen":
      return v.value ?? t("x509.unlimited");
    case "ctPoison":
      return t("x509.kind.ctPoison");
    default:
      return isHex(v) ? spaced(v.value ?? "") : (v.value ?? "");
  }
};
/** EKU / policy the server could not name: the OID itself is the value */
const unnamedValue = (v: X509ExtensionValue) =>
  (v.kind === "eku" || v.kind === "policy") && v.value === null;
const valueOid = (v: X509ExtensionValue) =>
  showOid.value && !unnamedValue(v) ? v.oid : null;

/* Computed */
const pk = computed(() => details.publicKey);
const pkAlgorithm = computed(() => {
  const p = pk.value;
  if (p.algorithm === "EC") {
    return "ECDSA";
  }
  return p.algorithm ?? p.oid;
});
const generalRows = computed(() => [
  { label: t("x509.version"), value: `V${details.version}` },
  {
    label: t("x509.serial"),
    value: spaced(details.serialNumber),
    mono: true,
    copy: details.serialNumber
  },
  {
    label: t("x509.sigAlg"),
    value: details.signatureAlgorithm.name ?? details.signatureAlgorithm.oid,
    oid: details.signatureAlgorithm.oid
  }
]);
const pkRows = computed(() => {
  const p = pk.value;
  const rows: { label: string; value: string; oid?: string }[] = [
    { label: t("x509.pkAlg"), value: pkAlgorithm.value, oid: p.oid }
  ];
  if (p.size) {
    rows.push({
      label: t("x509.pkSize"),
      value: t("x509.pkBits", { n: p.size })
    });
  }
  if (p.curve) {
    rows.push({ label: t("x509.pkCurve"), value: p.curve });
  }
  if (p.exponent) {
    rows.push({ label: t("x509.pkExponent"), value: p.exponent });
  }
  return rows;
});
const longBlocks = computed(() => [
  {
    label: pk.value.exponent ? t("x509.pkModulus") : t("x509.pkValue"),
    value: spaced(pk.value.value),
    copy: pk.value.value,
    hex: true
  },
  {
    label: t("x509.pkEncoded"),
    value: pk.value.encoded,
    copy: pk.value.encoded,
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
    <!-- Issued to / Issued by -->
    <section
      v-for="part in ['subject', 'issuer'] as const"
      :key="part"
      :aria-labelledby="`${oidSwitchId}-${part}`">
      <div class="flex gap-3 items-center justify-between mb-2">
        <h3 :id="`${oidSwitchId}-${part}`" class="mb-0! x-heading">
          {{ t(`x509.sections.${part}`) }}
        </h3>
        <label
          v-if="part === 'subject'"
          class="cursor-pointer flex gap-2 items-center text-ink-muted text-xs"
          :for="oidSwitchId">
          {{ t("x509.showOid") }}
          <ToggleSwitch v-model="showOid" :input-id="oidSwitchId" />
        </label>
      </div>
      <dl class="divide-hairline divide-y">
        <div
          v-for="(a, i) in details[part]"
          :key="`${a.oid}-${i}`"
          class="x-row">
          <dt>{{ attrLabel(a) }}</dt>
          <dd class="break-words text-ink">
            {{ a.value }}
            <span v-if="showOid || !a.key" class="x-oid">{{ a.oid }}</span>
          </dd>
        </div>
      </dl>
    </section>

    <!-- Validity -->
    <section :aria-labelledby="`${oidSwitchId}-validity`">
      <h3 :id="`${oidSwitchId}-validity`" class="x-heading">
        {{ t("x509.sections.validity") }}
      </h3>
      <dl class="divide-hairline divide-y">
        <div class="x-row">
          <dt>{{ t("x509.validity.notBefore") }}</dt>
          <dd class="num text-ink">{{ fmtDateTime(details.notBefore) }}</dd>
        </div>
        <div class="x-row">
          <dt>{{ t("x509.validity.notAfter") }}</dt>
          <dd class="num text-ink">{{ fmtDateTime(details.notAfter) }}</dd>
        </div>
      </dl>
    </section>

    <!-- Fingerprints -->
    <section :aria-labelledby="`${oidSwitchId}-fp`">
      <h3 :id="`${oidSwitchId}-fp`" class="x-heading">
        {{ t("x509.sections.fingerprints") }}
      </h3>
      <dl class="divide-hairline divide-y">
        <div
          v-for="fp in [
            { label: t('x509.sha256'), value: details.fingerprints.sha256 },
            { label: t('x509.sha1'), value: details.fingerprints.sha1 }
          ]"
          :key="fp.label"
          class="x-row">
          <dt>{{ fp.label }}</dt>
          <dd class="flex gap-1 items-start">
            <span class="break-words flex-1 font-code text-ink text-xs/5">
              {{ spaced(fp.value) }}
            </span>
            <Button
              class="h-7 shrink-0 w-7"
              icon="pi pi-copy"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="`${t('common.copy')}: ${fp.label}`"
              @click="copy(fp.value)"></Button>
          </dd>
        </div>
      </dl>
    </section>

    <!-- General -->
    <section :aria-labelledby="`${oidSwitchId}-general`">
      <h3 :id="`${oidSwitchId}-general`" class="x-heading">
        {{ t("x509.sections.general") }}
      </h3>
      <dl class="divide-hairline divide-y">
        <div v-for="row in generalRows" :key="row.label" class="x-row">
          <dt>{{ row.label }}</dt>
          <dd class="flex gap-1 items-start">
            <span
              class="break-words flex-1 min-w-0 text-ink"
              :class="row.mono ? 'font-code text-xs/5' : ''">
              {{ row.value }}
              <span v-if="showOid && row.oid" class="x-oid">{{ row.oid }}</span>
            </span>
            <Button
              v-if="row.copy"
              class="h-7 shrink-0 w-7"
              icon="pi pi-copy"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="`${t('common.copy')}: ${row.label}`"
              @click="copy(row.copy)"></Button>
          </dd>
        </div>
      </dl>
    </section>

    <!-- Public key -->
    <section :aria-labelledby="`${oidSwitchId}-pk`">
      <h3 :id="`${oidSwitchId}-pk`" class="x-heading">
        {{ t("x509.sections.publicKey") }}
      </h3>
      <dl class="divide-hairline divide-y">
        <div v-for="row in pkRows" :key="row.label" class="x-row">
          <dt>{{ row.label }}</dt>
          <dd class="break-all text-ink">
            {{ row.value }}
            <span v-if="showOid && row.oid" class="x-oid">{{ row.oid }}</span>
          </dd>
        </div>
        <div
          v-for="block in longBlocks"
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
              >{{ block.value }}</pre
            >
          </dd>
        </div>
      </dl>
    </section>

    <!-- Extensions -->
    <section :aria-labelledby="`${oidSwitchId}-ext`">
      <h3 :id="`${oidSwitchId}-ext`" class="x-heading">
        {{ t("x509.sections.extensions") }}
      </h3>
      <p v-if="details.extensions.length === 0" class="text-ink-muted text-sm">
        {{ t("x509.noExtensions") }}
      </p>
      <ul v-else class="flex flex-col gap-2.5">
        <li
          v-for="(ext, i) in details.extensions"
          :key="`${ext.oid}-${i}`"
          class="px-3.5 py-3 well">
          <div class="flex flex-wrap gap-x-2 gap-y-1 items-center">
            <span class="font-medium text-ink text-sm">{{ extName(ext) }}</span>
            <StatusPill
              v-if="ext.critical"
              tone="warn"
              :label="t('x509.critical')" />
            <span v-if="showOid || !ext.key" class="x-oid">{{ ext.oid }}</span>
          </div>

          <ul v-if="isList(ext)" class="flex flex-col gap-1 mt-2 text-sm">
            <li
              v-for="(v, j) in ext.values"
              :key="j"
              class="flex gap-2 items-baseline text-ink">
              <i
                class="pi pi-check text-[0.7rem] text-accent"
                aria-hidden="true"></i>
              <span class="break-words min-w-0">
                <span :class="{ 'font-code text-xs': unnamedValue(v) }">
                  {{ valueText(v) }}
                </span>
                <span v-if="!unnamedValue(v) && valueOid(v)" class="x-oid">
                  {{ valueOid(v) }}
                </span>
              </span>
            </li>
          </ul>
          <dl v-else class="flex flex-col gap-1.5 mt-2">
            <div
              v-for="(v, j) in ext.values"
              :key="j"
              class="gap-0.5 grid grid-cols-1 text-sm sm:gap-3 sm:grid-cols-[8.5rem_1fr]">
              <dt class="text-ink-muted">{{ kindLabel(v) }}</dt>
              <dd class="flex gap-1 items-start min-w-0">
                <span class="break-words flex-1 min-w-0 text-ink">
                  <span
                    :class="{
                      'font-code text-xs/5': isMono(v)
                    }">
                    {{ valueText(v) }}
                  </span>
                  <span v-if="!unnamedValue(v) && valueOid(v)" class="x-oid">
                    {{ valueOid(v) }}
                  </span>
                </span>
                <Button
                  v-if="isMono(v)"
                  class="-my-1 h-7 shrink-0 w-7"
                  icon="pi pi-copy"
                  severity="secondary"
                  size="small"
                  variant="text"
                  rounded
                  :aria-label="`${t('common.copy')}: ${kindLabel(v)}`"
                  @click="copy(copyText(v))"></Button>
              </dd>
            </div>
          </dl>
        </li>
      </ul>
    </section>
  </div>
</template>

<style scoped>
.x-heading {
  margin-bottom: 0.5rem;
  font-size: 0.6875rem;
  font-weight: 650;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--ink-faint);
}
.x-row {
  display: grid;
  grid-template-columns: 1fr;
  gap: 0.25rem;
  padding-block: 0.625rem;
  font-size: 0.875rem;
  @media (width >= 40rem) {
    grid-template-columns: 10rem 1fr;
    gap: 1rem;
  }
  & > dt {
    color: var(--ink-muted);
  }
  & > dd {
    min-width: 0;
  }
}
.x-oid {
  margin-inline-start: 0.375rem;
  font-family: var(--font-code, ui-monospace, monospace);
  font-size: 0.6875rem;
  color: var(--ink-faint);
  word-break: break-all;
}
</style>
