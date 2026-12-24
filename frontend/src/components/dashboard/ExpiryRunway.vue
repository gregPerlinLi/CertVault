<script setup lang="ts">
import type { RunwayItem } from "@utils/cert";
import { certPhase, daysLeft } from "@utils/cert";

// Properties
const props = defineProps<{
  items: RunwayItem[];
  canRenew: (variant: RunwayItem["variant"]) => boolean;
}>();

// Emits
const emit = defineEmits<{
  renew: [item: RunwayItem];
  open: [item: RunwayItem];
}>();

/* Services */
const { t, fmtDate } = useI18n();

/* Computed */
const HORIZON = 90;
const due = computed(() => {
  const now = Date.now();
  return props.items
    .filter(({ data }) => certPhase(data, now) !== "pending")
    .map((it) => ({ ...it, days: daysLeft(it.data, now) }))
    .filter(({ days }) => days <= HORIZON && days >= -30)
    .sort((a, b) => a.days - b.days);
});
const dayText = (d: number) =>
  d < 0
    ? t("dashboard.runway.expiredAgo", { n: -d })
    : d === 0
      ? t("dashboard.runway.today")
      : t("dashboard.runway.daysLeft", { n: d });
const pos = (d: number) =>
  `${(Math.max(0, Math.min(HORIZON, d)) / HORIZON) * 100}%`;
</script>

<template>
  <div class="flex flex-col gap-4 h-full">
    <!-- Track -->
    <div>
      <div class="relative h-9 track">
        <span class="warn-zone" aria-hidden="true"></span>
        <span
          v-for="(it, i) in due"
          :key="it.data.uuid"
          class="reveal tick"
          aria-hidden="true"
          :data-hot="it.days <= 30"
          :style="{ left: pos(it.days), '--i': Math.min(i, 10) * 0.4 }"></span>
      </div>
      <div
        class="flex justify-between mt-1.5 num text-[0.6875rem] text-ink-faint">
        <span>{{ t("dashboard.runway.scale0") }}</span>
        <span>{{ t("dashboard.runway.scale30") }}</span>
        <span>{{ t("dashboard.runway.scale60") }}</span>
        <span>{{ t("dashboard.runway.scale90") }}</span>
      </div>
    </div>

    <!-- List -->
    <Transition mode="out-in" name="fade">
      <p
        v-if="due.length === 0"
        class="flex grow items-center justify-center py-6 text-center text-ink-muted text-sm">
        <span class="flex flex-col gap-2 items-center">
          <i class="pi pi-check-circle text-success text-xl"></i>
          {{ t("dashboard.runway.clear") }}
        </span>
      </p>
      <ul v-else class="-mx-2 flex flex-col max-h-72 overflow-y-auto">
        <li
          v-for="(it, i) in due.slice(0, 8)"
          :key="it.data.uuid"
          class="flex gap-3 items-center px-2 py-2 reveal rounded-xl row"
          :style="{ '--i': i * 0.5 }">
          <button
            class="flex flex-col grow items-start min-w-0 text-left"
            type="button"
            @click="emit('open', it)">
            <span class="font-medium max-w-full text-ink text-sm truncate">
              {{ it.data.comment }}
            </span>
            <span class="num text-ink-faint text-xs">
              {{
                it.variant === "ca"
                  ? t("cert.ca")
                  : it.variant === "cross"
                    ? t("cross.certificate")
                    : t("cert.ssl")
              }}
              ·
              {{ fmtDate(it.data.notAfter) }}
            </span>
          </button>
          <span
            class="font-semibold num shrink-0 text-xs"
            :class="
              it.days < 0
                ? 'text-danger'
                : it.days <= 30
                  ? 'text-warn'
                  : 'text-ink-muted'
            ">
            {{ dayText(it.days) }}
          </span>
          <OperationButton
            v-if="canRenew(it.variant)"
            class="shrink-0"
            icon="pi-sync"
            :blocked="
              'externalIssuer' in it.data && it.data.externalIssuer
                ? t('cert.renewExternal')
                : undefined
            "
            :label="`${t('cert.op.renew')}: ${it.data.comment}`"
            @click="emit('renew', it)" />
        </li>
      </ul>
    </Transition>
  </div>
</template>

<style scoped>
.track {
  border-radius: 12px;
  background: var(--well);
  border: 1px solid var(--hairline);
  overflow: hidden;
}
.warn-zone {
  position: absolute;
  inset: 0 auto 0 0;
  width: 33.333%;
  background: linear-gradient(90deg, var(--warn-soft), transparent);
}
.tick {
  position: absolute;
  top: 22%;
  bottom: 22%;
  width: 3px;
  margin-left: -1.5px;
  border-radius: 3px;
  background: var(--accent);
  opacity: 0.75;
}
.tick[data-hot="true"] {
  background: var(--warn);
  opacity: 1;
}
.row {
  transition: background-color var(--dur-fast) ease;
}
.row:hover {
  background: var(--accent-soft);
}
</style>
