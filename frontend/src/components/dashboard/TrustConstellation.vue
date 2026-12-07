<script setup lang="ts">
import type { CaInfoDTO, CertInfoDTO } from "@api/types";
import type { CertPhase } from "@utils/cert";
import { certPhase, daysLeft, lifeLeft } from "@utils/cert";

// Properties
const props = defineProps<{
  cas: CaInfoDTO[];
  certs: CertInfoDTO[];
  truncated?: number | null;
}>();

// Emits
const emit = defineEmits<{
  open: [variant: "ca" | "ssl", data: CaInfoDTO | CertInfoDTO];
}>();

/* Services */
const { t } = useI18n();

/* Types */
interface Star {
  id: string;
  kind: "root" | "mid" | "leaf";
  x: number;
  y: number;
  r: number;
  phase: CertPhase | "disabled";
  glow: number;
  label: string;
  days: number;
  data: CaInfoDTO | CertInfoDTO;
}

/* Layout */
const W = 640;
const H = 340;
const PAD = 26;

// Deterministic 0..1 noise from a uuid
const hash = (s: string, salt = 0) => {
  let h = 2166136261 ^ salt;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return ((h >>> 0) % 10000) / 10000;
};

const spread = (n: number, i: number) =>
  n <= 1 ? H / 2 : PAD + ((H - PAD * 2) * i) / (n - 1);

const stars = computed(() => {
  const now = Date.now();
  const byId = new Map<string, Star>();

  const roots = props.cas.filter((c) => c.parentCa === null);
  const mids = props.cas.filter((c) => c.parentCa !== null);

  const mkCa = (c: CaInfoDTO, kind: "root" | "mid", x: number, y: number) => {
    const phase = c.available ? certPhase(c, now) : "disabled";
    const star: Star = {
      id: c.uuid,
      kind,
      x,
      y,
      r: kind === "root" ? 7 : 5,
      phase,
      glow:
        phase === "live" || phase === "expiring"
          ? 0.4 + lifeLeft(c, now) * 0.6
          : 0.35,
      label: c.comment,
      days: daysLeft(c, now),
      data: c
    };
    byId.set(c.uuid, star);
    return star;
  };

  const rootStars = roots.map((c, i) =>
    mkCa(c, "root", 70 + hash(c.uuid) * 40, spread(roots.length, i))
  );

  // Intermediates sit near their parent when it is known
  const midStars = mids
    .map((c, i) => ({
      c,
      y: byId.get(c.parentCa!)?.y ?? spread(mids.length, i)
    }))
    .sort((a, b) => a.y - b.y)
    .map(({ c }, i) =>
      mkCa(c, "mid", 230 + hash(c.uuid) * 90, spread(mids.length, i))
    );

  // Leaves cluster around their issuing CA
  const leafStars = props.certs.map((c) => {
    const parent = byId.get(c.caUuid);
    const baseY = parent?.y ?? PAD + hash(c.uuid, 7) * (H - PAD * 2);
    const y = Math.min(
      H - PAD / 2,
      Math.max(PAD / 2, baseY + (hash(c.uuid, 3) - 0.5) * 110)
    );
    const x = 420 + hash(c.uuid, 5) * (W - 420 - PAD);
    const phase = certPhase(c, now);
    return {
      id: c.uuid,
      kind: "leaf",
      x,
      y,
      r: 2.2 + lifeLeft(c, now) * 1.6,
      phase,
      glow:
        phase === "live" || phase === "expiring"
          ? 0.35 + lifeLeft(c, now) * 0.65
          : 0.3,
      label: c.comment,
      days: daysLeft(c, now),
      data: c
    } satisfies Star;
  });

  return { all: [...rootStars, ...midStars, ...leafStars], byId };
});

const links = computed(() => {
  const { all, byId } = stars.value;
  const ret: { id: string; d: string; dim: boolean }[] = [];
  for (const s of all) {
    const parentId =
      s.kind === "leaf"
        ? (s.data as CertInfoDTO).caUuid
        : (s.data as CaInfoDTO).parentCa;
    const p = parentId ? byId.get(parentId) : undefined;
    if (!p) {
      continue;
    }
    const mx = (p.x + s.x) / 2;
    ret.push({
      id: s.id,
      d: `M${p.x},${p.y} C${mx},${p.y} ${mx},${s.y} ${s.x},${s.y}`,
      dim: s.phase === "expired" || s.phase === "disabled"
    });
  }
  return ret;
});

const counts = computed(() => {
  const c = { live: 0, expiring: 0, expired: 0, other: 0 };
  for (const s of stars.value.all) {
    if (s.phase === "live") c.live++;
    else if (s.phase === "expiring") c.expiring++;
    else if (s.phase === "expired") c.expired++;
    else c.other++;
  }
  return c;
});

/* Focus readout */
const focused = ref<Star | null>(null);
const phaseLabel = (s: Star) =>
  ({
    live: t("dashboard.sky.live"),
    expiring: t("dashboard.sky.expiring"),
    expired: t("dashboard.sky.expired"),
    pending: t("dashboard.sky.pending"),
    disabled: t("dashboard.sky.disabled")
  })[s.phase];
const ariaFor = (s: Star) =>
  `${s.label} · ${phaseLabel(s)} · ${t("dashboard.sky.remaining", { n: Math.max(0, s.days) })}`;
const open = (s: Star) =>
  emit("open", s.kind === "leaf" ? "ssl" : "ca", s.data);
</script>

<template>
  <div class="flex flex-col gap-3">
    <div
      v-if="stars.all.length === 0"
      class="flex h-64 items-center justify-center px-8 text-center text-ink-muted text-sm">
      {{ t("dashboard.sky.empty") }}
    </div>

    <div v-else class="relative sky-well">
      <!-- Column captions -->
      <div
        class="absolute flex font-semibold inset-x-0 justify-between pointer-events-none px-4 text-[0.6875rem] text-ink-faint top-2.5 tracking-[0.08em] uppercase">
        <span>{{ t("dashboard.sky.roots") }}</span>
        <span>{{ t("dashboard.sky.intermediates") }}</span>
        <span>{{ t("dashboard.sky.leaves") }}</span>
      </div>

      <svg
        class="block h-auto w-full"
        role="group"
        :aria-label="t('dashboard.sky.title')"
        :viewBox="`0 0 ${W} ${H}`">
        <defs>
          <radialGradient id="star-halo">
            <stop offset="0%" stop-color="var(--star-halo)" />
            <stop
              offset="100%"
              stop-color="var(--star-halo)"
              stop-opacity="0" />
          </radialGradient>
        </defs>

        <!-- Trust links -->
        <g fill="none" stroke-linecap="round">
          <path
            v-for="l in links"
            :key="l.id"
            class="link"
            :class="{ 'link-dim': l.dim, 'link-hot': focused?.id === l.id }"
            :d="l.d" />
        </g>

        <!-- Stars -->
        <g
          v-for="s in stars.all"
          :key="s.id"
          class="star"
          role="button"
          tabindex="0"
          :aria-label="ariaFor(s)"
          :data-phase="s.phase"
          :transform="`translate(${s.x} ${s.y})`"
          @blur="focused = null"
          @click="open(s)"
          @focus="focused = s"
          @keydown.enter.prevent="open(s)"
          @keydown.space.prevent="open(s)"
          @mouseenter="focused = s"
          @mouseleave="focused = null">
          <circle
            v-if="s.kind !== 'leaf'"
            fill="url(#star-halo)"
            :opacity="s.glow"
            :r="s.r * 3.2" />
          <circle class="hit" fill="transparent" :r="Math.max(9, s.r + 5)" />
          <circle class="core" :opacity="s.glow" :r="s.r" />
          <circle
            v-if="s.kind === 'root'"
            class="ring"
            fill="none"
            :r="s.r + 4" />
        </g>
      </svg>
    </div>

    <!-- Readout + legend -->
    <div class="flex flex-wrap gap-x-5 gap-y-2 items-center min-h-6 text-xs">
      <Transition name="fade" mode="out-in">
        <p
          v-if="focused"
          :key="focused.id"
          class="min-w-0 text-ink text-sm truncate">
          <span class="font-semibold">{{ focused.label }}</span>
          <span class="text-ink-muted">
            · {{ phaseLabel(focused) }}
            <template
              v-if="focused.phase === 'live' || focused.phase === 'expiring'">
              · {{ t("dashboard.sky.remaining", { n: focused.days }) }}
            </template>
          </span>
        </p>
        <div
          v-else
          class="flex flex-wrap gap-x-4 gap-y-1 items-center text-ink-muted">
          <span class="legend" data-phase="live">
            <span class="num">{{ counts.live }}</span>
            {{ t("dashboard.sky.live") }}
          </span>
          <span class="legend" data-phase="expiring">
            <span class="num">{{ counts.expiring }}</span>
            {{ t("dashboard.sky.expiring") }}
          </span>
          <span class="legend" data-phase="expired">
            <span class="num">{{ counts.expired }}</span>
            {{ t("dashboard.sky.expired") }}
          </span>
          <span class="text-ink-faint">{{ t("dashboard.sky.openHint") }}</span>
        </div>
      </Transition>
      <span v-if="truncated" class="ml-auto text-ink-faint">
        {{ t("dashboard.sky.truncated", { n: truncated }) }}
      </span>
    </div>
  </div>
</template>

<style scoped>
.sky-well {
  border-radius: var(--island-radius-sm);
  background:
    radial-gradient(120% 90% at 10% 50%, var(--accent-soft), transparent 60%),
    var(--well);
  border: 1px solid var(--hairline);
  overflow: hidden;
}

.link {
  stroke: var(--star-link);
  stroke-width: 1;
  transition:
    stroke var(--dur-fast) ease,
    stroke-width var(--dur-fast) ease;
}
.link-dim {
  stroke-dasharray: 2 4;
  opacity: 0.6;
}
.link-hot {
  stroke: var(--accent);
  stroke-width: 1.75;
}

.star {
  cursor: pointer;
  outline: none;
}
.star .core {
  fill: var(--star-live);
  transition: transform var(--dur) var(--ease-spring);
  transform-box: fill-box;
  transform-origin: center;
}
.star[data-phase="expiring"] .core {
  fill: var(--star-warn);
}
.star[data-phase="expired"] .core,
.star[data-phase="pending"] .core,
.star[data-phase="disabled"] .core {
  fill: var(--star-dead);
}
.star .ring {
  stroke: var(--star-live);
  stroke-opacity: 0.35;
  stroke-width: 1;
}
.star:hover .core,
.star:focus-visible .core {
  transform: scale(1.6);
}
.star:focus-visible .hit {
  stroke: var(--accent);
  stroke-width: 1.5;
}

.legend {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}
.legend::before {
  content: "";
  width: 0.5rem;
  height: 0.5rem;
  border-radius: 999px;
  background: var(--star-live);
}
.legend[data-phase="expiring"]::before {
  background: var(--star-warn);
}
.legend[data-phase="expired"]::before {
  background: var(--star-dead);
}
</style>
