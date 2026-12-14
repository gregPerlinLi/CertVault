<script setup lang="ts">
import type { CertChainDTO, CertChainItem } from "@api/types";

const { result } = defineProps<{ result: CertChainDTO }>();

/* Services */
const { t, fmtDateTime } = useI18n();

/* Reactive */
// Root first, like a browser's certificate hierarchy
const hierarchy = computed(() => [...result.chain].reverse());
const selected = ref(0);
watch(
  () => result,
  () => (selected.value = 0),
  { immediate: true }
);
const current = computed<CertChainItem | undefined>(
  () =>
    result.chain[selected.value] ??
    result.unrelated[selected.value - result.chain.length]
);

const addedFromStore = computed(
  () => result.chain.filter((c) => c.source === "TRUST_STORE").length
);
const addedFromPlatform = computed(
  () => result.chain.filter((c) => c.source === "PLATFORM").length
);

/* Helpers */
const commonName = (c: CertChainItem) => {
  const s = c.details.subject;
  return (
    s.find((a) => a.key === "CN")?.value ??
    s.find((a) => a.key === "O")?.value ??
    s.map((a) => a.value).join(", ") ??
    "—"
  );
};
const role = (c: CertChainItem, chainIdx: number | null) => {
  if (chainIdx === null) {
    return t("tools.chain.unrelated");
  }
  if (c.selfSigned) {
    return t("tools.chain.root");
  }
  if (chainIdx === 0 && !(c.ca && result.chain.length === 1)) {
    return t("tools.chain.leaf");
  }
  return t("tools.chain.intermediate");
};
const where = (c: CertChainItem) =>
  c.source === "PLATFORM"
    ? t("tools.chain.fromPlatform")
    : c.inputIndex === null
      ? t("tools.chain.fromStore")
      : t("tools.chain.position", { n: c.inputIndex + 1 });
/** Platform CA name the user may see */
const platformName = (c: CertChainItem) =>
  c.platformCa?.accessible ? (c.platformCa.comment ?? null) : null;
const now = Date.now();
const validity = (c: CertChainItem) => {
  if (new Date(c.details.notAfter).getTime() < now) {
    return { tone: "danger" as const, label: t("tools.chain.expired") };
  }
  if (new Date(c.details.notBefore).getTime() > now) {
    return { tone: "warn" as const, label: t("tools.chain.notYetValid") };
  }
  return null;
};
const sigState = (c: CertChainItem) =>
  c.signatureValid === true
    ? null
    : c.signatureValid === false
      ? { tone: "danger" as const, label: t("tools.chain.badSignature") }
      : c.selfSigned
        ? null
        : { tone: "warn" as const, label: t("tools.chain.issuerMissing") };
/** Where a CA comes from: this platform (accent) or the system trust store (success) */
const originPills = (c: CertChainItem) => {
  const pills: { tone: "accent" | "success"; label: string }[] = [];
  if (c.platformCa) {
    pills.push({
      tone: "accent",
      label:
        c.source === "PLATFORM"
          ? t("tools.chain.addedFromPlatform")
          : t("tools.chain.platformCa")
    });
  }
  if (c.source === "TRUST_STORE") {
    pills.push({ tone: "success", label: t("tools.chain.addedFromStore") });
  } else if (
    c.source === "TRUST_STORE_MATCH" ||
    (c.selfSigned && result.rootTrusted && c === result.chain.at(-1))
  ) {
    pills.push({ tone: "success", label: t("tools.chain.trusted") });
  }
  return pills;
};

const status = computed(() => {
  switch (result.status) {
    case "COMPLETE":
      return result.rootTrusted
        ? {
            tone: "success" as const,
            icon: "pi-verified",
            label: t("tools.chain.statusTrusted")
          }
        : result.rootPlatform
          ? {
              tone: "success" as const,
              icon: "pi-verified",
              label: t("tools.chain.statusPlatform")
            }
          : {
              tone: "success" as const,
              icon: "pi-check-circle",
              label: t("tools.chain.statusComplete")
            };
    case "INCOMPLETE":
      return {
        tone: "warn" as const,
        icon: "pi-exclamation-circle",
        label: t("tools.chain.statusIncomplete")
      };
    default:
      return {
        tone: "danger" as const,
        icon: "pi-times-circle",
        label: t("tools.chain.statusBroken")
      };
  }
});
</script>

<template>
  <div class="flex flex-col gap-5">
    <!-- Summary -->
    <div class="flex flex-col gap-1.5">
      <p
        class="flex font-semibold gap-2 items-center text-sm"
        :class="{
          'text-success': status.tone === 'success',
          'text-warn': status.tone === 'warn',
          'text-danger': status.tone === 'danger'
        }"
        role="status">
        <i class="pi" :class="status.icon" aria-hidden="true"></i>
        {{ status.label }}
      </p>
      <p class="text-ink-muted text-xs">
        {{ t("tools.chain.count", { n: result.chain.length }) }}
        <template v-if="addedFromPlatform > 0">
          · {{ t("tools.chain.platformCount", { n: addedFromPlatform }) }}
        </template>
        <template v-if="addedFromStore > 0">
          · {{ t("tools.chain.storeCount", { n: addedFromStore }) }}
        </template>
        <template v-if="result.unrelated.length > 0">
          ·
          {{ t("tools.chain.unrelatedCount", { n: result.unrelated.length }) }}
        </template>
        <template v-if="result.duplicates > 0">
          · {{ t("tools.chain.duplicates", { n: result.duplicates }) }}
        </template>
      </p>
    </div>

    <!-- Trust star map -->
    <section :aria-label="t('dashboard.sky.title')">
      <h3 class="x-heading">{{ t("dashboard.sky.title") }}</h3>
      <ChainConstellation
        :chain="result.chain"
        :root-trusted="result.rootTrusted"
        :label="commonName"
        :role="role"
        :selected="selected"
        @select="selected = $event" />
    </section>

    <!-- Hierarchy -->
    <section :aria-label="t('tools.chain.hierarchy')">
      <h3 class="x-heading">{{ t("tools.chain.hierarchy") }}</h3>
      <ol
        class="chain-tree well"
        role="listbox"
        :aria-label="t('tools.chain.hierarchy')">
        <li
          v-for="(c, depth) in hierarchy"
          :key="`${c.inputIndex}-${depth}`"
          :style="{ '--depth': depth }">
          <button
            class="chain-node"
            role="option"
            type="button"
            :aria-selected="selected === result.chain.length - 1 - depth"
            @click="selected = result.chain.length - 1 - depth">
            <i
              class="chain-icon pi"
              :class="c.selfSigned || c.ca ? 'pi-building-columns' : 'pi-file'"
              aria-hidden="true"></i>
            <span class="flex flex-col min-w-0">
              <span class="font-medium text-ink text-sm truncate">
                {{ commonName(c) }}
              </span>
              <span class="text-ink-faint text-xs">
                {{ role(c, result.chain.length - 1 - depth) }} ·
                {{
                  t("tools.chain.until", {
                    date: fmtDateTime(c.details.notAfter)
                  })
                }}
              </span>
            </span>
            <span
              v-if="validity(c) || sigState(c) || originPills(c).length"
              class="chain-pills flex flex-wrap gap-1 ml-auto shrink-0">
              <StatusPill
                v-for="p in originPills(c)"
                :key="p.label"
                dot
                :label="p.label"
                :tone="p.tone" />
              <StatusPill
                v-if="validity(c)"
                dot
                :label="validity(c)!.label"
                :tone="validity(c)!.tone" />
              <StatusPill
                v-if="sigState(c)"
                dot
                :label="sigState(c)!.label"
                :tone="sigState(c)!.tone" />
            </span>
          </button>
        </li>
      </ol>
    </section>

    <!-- Unrelated -->
    <section v-if="result.unrelated.length > 0">
      <h3 class="x-heading">{{ t("tools.chain.unrelated") }}</h3>
      <p class="mb-2 text-ink-muted text-xs">
        {{ t("tools.chain.unrelatedHint") }}
      </p>
      <ul
        class="chain-tree well"
        role="listbox"
        :aria-label="t('tools.chain.unrelated')">
        <li v-for="(c, i) in result.unrelated" :key="c.inputIndex ?? i">
          <button
            class="chain-node"
            role="option"
            type="button"
            :aria-selected="selected === result.chain.length + i"
            @click="selected = result.chain.length + i">
            <i class="chain-icon pi pi-file" aria-hidden="true"></i>
            <span class="flex flex-col min-w-0">
              <span class="font-medium text-ink text-sm truncate">
                {{ commonName(c) }}
              </span>
              <span class="text-ink-faint text-xs">
                {{ where(c) }}
              </span>
            </span>
          </button>
        </li>
      </ul>
    </section>

    <!-- Details of the selected certificate -->
    <section
      v-if="current"
      class="border-hairline border-t pt-4"
      :aria-label="t('tools.chain.details', { name: commonName(current) })">
      <h3 class="font-semibold mb-1 text-base text-ink">
        {{ commonName(current) }}
      </h3>
      <p
        class="text-ink-faint text-xs"
        :class="current.platformCa ? 'mb-2' : 'mb-4'">
        {{ where(current) }}
      </p>
      <p
        v-if="current.platformCa"
        class="flex flex-wrap gap-x-2 gap-y-1 items-center mb-4 platform-note text-sm">
        <i class="pi pi-building-columns text-accent" aria-hidden="true"></i>
        <template v-if="current.platformCa.accessible">
          {{
            t("tools.chain.platformNote", { name: platformName(current) ?? "" })
          }}
          <StatusPill
            v-if="current.platformCa.available === false"
            dot
            tone="muted"
            :label="t('tools.chain.platformDisabled')" />
          <span class="font-code text-ink-faint text-xs">{{
            current.platformCa.uuid
          }}</span>
        </template>
        <template v-else>{{ t("tools.chain.platformHidden") }}</template>
      </p>
      <X509Details :key="selected" :details="current.details" />
    </section>
  </div>
</template>

<style scoped>
.platform-note {
  padding: 0.5rem 0.75rem;
  border-radius: 12px;
  color: var(--ink);
  background: var(--accent-soft);
}
.chain-tree {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 0.375rem;
}
.chain-tree > li {
  position: relative;
  padding-inline-start: calc(var(--depth, 0) * 1.25rem);
}
/* Elbow connecting a node to its issuer above */
.chain-tree > li + li::before {
  content: "";
  position: absolute;
  top: -0.75rem;
  left: calc((var(--depth, 0) - 1) * 1.25rem + 1.0625rem);
  width: 0.875rem;
  height: 2.125rem;
  border-left: 1.5px solid var(--hairline-strong, var(--hairline));
  border-bottom: 1.5px solid var(--hairline-strong, var(--hairline));
  border-bottom-left-radius: 6px;
  pointer-events: none;
}
ul.chain-tree > li + li::before {
  display: none;
}
.chain-node {
  display: flex;
  align-items: center;
  gap: 0.625rem;
  width: 100%;
  min-height: 2.75rem;
  padding: 0.5rem 0.625rem;
  border-radius: 12px;
  text-align: start;
  transition: background-color var(--dur-fast) ease;
}
.chain-node:hover {
  background: color-mix(in srgb, var(--accent-soft), transparent 40%);
}
.chain-node[aria-selected="true"] {
  background: var(--accent-soft);
  box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--accent), transparent 60%);
}
.chain-node:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}
.chain-node > span:nth-child(2) {
  flex: 1 1 0;
}
@media (width < 40rem) {
  .chain-node {
    flex-wrap: wrap;
  }
  .chain-pills {
    flex-basis: 100%;
    margin-inline-start: 1.5rem;
  }
}
.chain-icon {
  flex-shrink: 0;
  color: var(--accent);
  font-size: 0.875rem;
}
@media (width < 40rem) {
  .chain-tree > li {
    padding-inline-start: calc(var(--depth, 0) * 0.75rem);
  }
  .chain-tree > li + li::before {
    left: calc((var(--depth, 0) - 1) * 0.75rem + 1.0625rem);
    width: 0.5rem;
  }
}
</style>
