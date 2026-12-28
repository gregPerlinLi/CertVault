<script setup lang="ts">
// Lifetime of an API token: a preset number of days, never, or an exact date and time
export interface TokenExpiry {
  /** Days from now, 0 for never; ignored when custom */
  days: number;
  /** Exact expiry, used when custom */
  at: Date | null;
  custom: boolean;
}

const model = defineModel<TokenExpiry>({ required: true });
const {
  inputId,
  disabled = false,
  keepOption = false,
  keepLabel,
  maxDays
} = defineProps<{
  inputId: string;
  disabled?: boolean;
  /** Offer an option meaning "no change" (days = -1) */
  keepOption?: boolean;
  keepLabel?: string;
  /** Longest lifetime; also rules out never */
  maxDays?: number;
}>();

/* Services */
const { t, fmtDateTime } = useI18n();

/** The server allows up to 3650 days */
const MAX_DAYS = 3650;
const CUSTOM = -2;

/* Computed */
const options = computed(() =>
  [
    ...(keepOption
      ? [{ label: keepLabel ?? t("tokens.expKeep"), value: -1 }]
      : []),
    { label: t("tokens.exp7"), value: 7 },
    { label: t("tokens.exp30"), value: 30 },
    { label: t("tokens.exp90"), value: 90 },
    { label: t("tokens.exp365"), value: 365 },
    { label: t("tokens.exp0"), value: 0 },
    { label: t("tokens.expCustom"), value: CUSTOM }
  ].filter(
    ({ value }) =>
      maxDays === undefined || value < 0 || (value > 0 && value <= maxDays)
  )
);
const selected = computed({
  get: () => (model.value.custom ? CUSTOM : model.value.days),
  set: (v: number) => {
    if (v === CUSTOM) {
      model.value = {
        days: model.value.days,
        // A sensible starting point: 30 days ahead, on the hour
        at:
          model.value.at ??
          new Date(
            Math.ceil((Date.now() + 30 * 86_400_000) / 3_600_000) * 3_600_000
          ),
        custom: true
      };
    } else {
      model.value = { days: v, at: model.value.at, custom: false };
    }
  }
});
const minDate = computed(() => new Date(Date.now() + 60_000));
const maxDate = computed(
  () => new Date(Date.now() + (maxDays ?? MAX_DAYS) * 86_400_000)
);
/** What the selection means, e.g. "Expires 2027-03-19 10:00" */
const preview = computed(() => {
  const v = model.value;
  if (v.custom) {
    return v.at ? t("tokens.expiresOn", { date: fmtDateTime(v.at) }) : "";
  }
  if (v.days < 0) {
    return "";
  }
  return v.days === 0
    ? t("tokens.neverExpires")
    : t("tokens.expiresOn", {
        date: fmtDateTime(new Date(Date.now() + v.days * 86_400_000))
      });
});
</script>

<template>
  <div class="flex flex-col">
    <Select
      v-model="selected"
      class="mb-2"
      option-label="label"
      option-value="value"
      :disabled="disabled"
      :label-id="inputId"
      :options="options" />
    <Collapse :open="model.custom">
      <div class="pb-2">
        <DatePicker
          v-model="model.at"
          class="w-full"
          date-format="yy-mm-dd"
          hour-format="24"
          :aria-label="t('tokens.expCustomLabel')"
          :disabled="disabled"
          :input-id="`${inputId}-at`"
          :max-date="maxDate"
          :min-date="minDate"
          show-icon
          show-time />
      </div>
    </Collapse>
    <Transition mode="out-in" name="preview">
      <p v-if="preview" :key="preview" class="num text-ink-muted text-xs">
        {{ preview }}
      </p>
    </Transition>
  </div>
</template>

<style scoped>
.preview-enter-active,
.preview-leave-active {
  transition: opacity var(--dur-fast) var(--ease-out);
}
.preview-enter-from,
.preview-leave-to {
  opacity: 0;
}
</style>
