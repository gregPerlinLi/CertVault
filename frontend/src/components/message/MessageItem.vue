<script setup lang="ts">
// One message: opens what it is about. Announcements have no page and expand instead
import type { MessageDTO } from "@api/types";

// Properties
const { message, compact } = defineProps<{
  message: MessageDTO;
  /** In the panel of the header: shorter, without actions */
  compact?: boolean;
}>();

// Emits
defineEmits<{ open: [] }>();

/* Services */
const { t, fmtRelative, fmtDateTime } = useI18n();
const { title, detail, status, look, target } = useMessageText();
const uid = useId();

/* Reactive */
const expanded = ref(false);

/* Computed */
const second = computed(() => detail(message));
const state = computed(() => status(message));
const body = computed(() => (compact ? undefined : message.data.body));
const leads = computed(
  () => compact || !!body.value || target(message) !== undefined
);
</script>

<template>
  <div
    class="msg"
    :data-compact="compact || undefined"
    :data-unread="!message.read || undefined">
    <component
      :is="leads ? 'button' : 'div'"
      class="msg-main"
      :aria-controls="body ? `${uid}-body` : undefined"
      :aria-expanded="body ? expanded : undefined"
      :type="leads ? 'button' : undefined"
      @click="
        if (body) expanded = !expanded;
        if (leads) $emit('open');
      ">
      <span class="msg-icon" aria-hidden="true" :data-tone="look(message).tone">
        <i class="pi" :class="look(message).icon"></i>
      </span>
      <span class="flex flex-col flex-1 gap-0.5 min-w-0">
        <span class="msg-title">
          {{ title(message) }}
          <span v-if="!message.read" class="sr-only">
            {{ t("messages.unread") }}
          </span>
        </span>
        <span v-if="second" class="msg-detail">{{ second }}</span>
        <span class="flex flex-wrap gap-x-2 gap-y-1 items-center mt-0.5">
          <span
            class="num text-ink-faint text-xs"
            :title="fmtDateTime(message.createdAt)">
            {{ fmtRelative(message.createdAt) }}
          </span>
          <StatusPill
            v-if="state"
            dot
            :label="state.label"
            :tone="state.tone" />
          <span v-if="body" class="text-accent text-xs">
            {{ t(expanded ? "messages.less" : "messages.more") }}
          </span>
        </span>
      </span>
      <Transition name="fade">
        <span v-if="!message.read" class="msg-dot" aria-hidden="true"></span>
      </Transition>
    </component>
    <div v-if="$slots.actions" class="flex gap-1 items-center shrink-0">
      <slot name="actions"></slot>
    </div>
    <Collapse v-if="body" :id="`${uid}-body`" class="msg-body" :open="expanded">
      <p
        class="break-words leading-relaxed pb-1 pt-2 text-ink text-sm whitespace-pre-line">
        {{ body }}
      </p>
    </Collapse>
  </div>
</template>

<style scoped>
.msg {
  display: flex;
  flex-wrap: wrap;
  gap: 0 0.5rem;
  align-items: center;
  padding: 0.75rem 1.25rem;
  transition: background-color var(--dur-fast) ease;
}
.msg[data-compact] {
  padding: 0.625rem 0.75rem;
  border-radius: 14px;
}
.msg:has(button.msg-main:hover) {
  background: var(--accent-soft);
}
.msg-main {
  display: flex;
  flex: 1 1 0;
  gap: 0.75rem;
  align-items: flex-start;
  min-width: 0;
  text-align: left;
}
button.msg-main {
  cursor: pointer;
}
.msg-main:focus-visible {
  border-radius: 14px;
}
.msg-icon {
  display: grid;
  flex-shrink: 0;
  place-items: center;
  width: 2.25rem;
  height: 2.25rem;
  border-radius: 12px;
  color: var(--accent);
  background: var(--accent-soft);
}
.msg-icon[data-tone="warn"] {
  color: var(--warn);
  background: var(--warn-soft);
}
.msg-icon[data-tone="danger"] {
  color: var(--danger);
  background: var(--danger-soft);
}
.msg-icon[data-tone="success"] {
  color: var(--success);
  background: var(--success-soft);
}
.msg-icon[data-tone="muted"] {
  color: var(--ink-muted);
  background: var(--well);
}
.msg-title {
  color: var(--ink-muted);
  font-size: 0.875rem;
  overflow-wrap: anywhere;
  transition: color var(--dur) var(--ease-out);
}
.msg[data-unread] .msg-title {
  color: var(--ink);
  font-weight: 600;
}
.msg-detail {
  color: var(--ink-muted);
  font-size: 0.75rem;
  overflow-wrap: anywhere;
}
.msg[data-compact] .msg-detail {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}
.msg-dot {
  flex-shrink: 0;
  width: 0.5rem;
  height: 0.5rem;
  margin-top: 0.375rem;
  border-radius: 999px;
  background: var(--accent);
}
.msg-body {
  flex-basis: 100%;
  padding-left: 3rem;
}
</style>
