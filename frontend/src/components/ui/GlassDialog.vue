<script setup lang="ts">
/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const {
  closable = true,
  width = "32rem",
  tone = "accent"
} = defineProps<{
  title: string;
  subtitle?: string;
  icon?: string;
  closable?: boolean;
  width?: string;
  tone?: "accent" | "danger" | "success";
}>();

/* Services */
const { t } = useI18n();
const isPhone = useMediaQuery("(max-width: 639px)");
</script>

<template>
  <Dialog
    v-model:visible="visible"
    class="glass-dialog"
    :closable="false"
    :close-on-escape="closable"
    :draggable="false"
    :position="isPhone ? 'bottom' : 'center'"
    :style="{ width: isPhone ? '100vw' : `min(${width}, calc(100vw - 2rem))` }"
    block-scroll
    modal>
    <template #container>
      <div class="flex flex-col max-h-[inherit] min-h-0">
        <!-- Header -->
        <header class="flex gap-3.5 items-start px-6 pb-4 pt-5">
          <span v-if="icon" class="dlg-icon" :data-tone="tone">
            <Transition mode="out-in" name="pop">
              <i :key="icon" class="pi" :class="icon"></i>
            </Transition>
          </span>
          <div class="flex flex-col gap-0.5 grow min-w-0 pt-0.5">
            <h2
              class="font-semibold text-ink text-lg leading-snug text-balance">
              <Transition mode="out-in" name="swap">
                <span :key="title">{{ title }}</span>
              </Transition>
            </h2>
            <p v-if="subtitle" class="text-ink-muted text-sm truncate">
              {{ subtitle }}
            </p>
          </div>
          <Button
            v-if="closable"
            class="-mr-2 -mt-1 shrink-0"
            icon="pi pi-times"
            severity="secondary"
            variant="text"
            rounded
            :aria-label="t('common.close')"
            @click="visible = false"></Button>
        </header>

        <!-- Body -->
        <div v-auto-height class="min-h-0 overflow-y-auto">
          <div class="px-6 pb-5">
            <slot></slot>
          </div>
        </div>

        <!-- Footer -->
        <footer
          v-if="$slots.footer"
          class="border-hairline border-t flex flex-wrap gap-2 items-center justify-end px-6 py-4">
          <slot name="footer"></slot>
        </footer>
      </div>
    </template>
  </Dialog>
</template>

<style scoped>
.dlg-icon {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 2.5rem;
  height: 2.5rem;
  border-radius: 14px;
  color: var(--accent);
  background: var(--accent-soft);
  box-shadow: inset 0 1px 0 var(--glass-highlight);
}
.dlg-icon {
  transition:
    color var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out);
}
.dlg-icon[data-tone="danger"] {
  color: var(--danger);
  background: var(--danger-soft);
}
.dlg-icon[data-tone="success"] {
  color: var(--success);
  background: var(--success-soft);
}
</style>
