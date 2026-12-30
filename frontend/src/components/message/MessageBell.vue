<script setup lang="ts">
// The bell in the header: number of unread messages, and the newest ones in a panel
import type { MessageDTO } from "@api/types";
import { getMessages } from "@api/user/message";
import Popover from "primevue/popover";

/** Messages in the panel */
const LIMIT = 6;

/* Services */
const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const { error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();
const { unread, refresh, markRead, markAllRead } = useMessages();
const { target } = useMessageText();

/* Reactive */
const panel = useTemplateRef<InstanceType<typeof Popover>>("panel");
const open = ref(false);
const messages = ref<MessageDTO[] | null>(null);
const failed = ref(false);
/** Rings once when something new arrives */
const ringing = ref(false);

/* Actions */
const load = async () => {
  failed.value = false;
  try {
    const page = await getMessages({
      page: 1,
      limit: LIMIT,
      abort: { signal: getSignal() }
    });
    messages.value = page.list ?? [];
  } catch {
    failed.value = isActive.value && messages.value === null;
  }
};
const onOpen = (m: MessageDTO) => {
  panel.value?.hide();
  if (!m.read) {
    m.read = true;
    markRead([m]).catch(() => undefined);
  }
  void router.push(target(m) ?? "/dashboard/messages");
};
const readAll = async () => {
  try {
    await markAllRead();
    messages.value?.forEach((m) => (m.read = true));
  } catch (err: unknown) {
    error((err as Error).message, t("messages.failed"));
  }
};

/* Watches */
watch(() => route.path, refresh, { immediate: true });
useIntervalFn(() => {
  if (!document.hidden) {
    void refresh();
  }
}, 30_000);
watch(unread, (now, before) => {
  ringing.value = now > before;
  if (open.value) {
    void load();
  }
});
</script>

<template>
  <span class="bell">
    <Button
      v-tooltip.bottom="{ value: t('nav.messages'), disabled: open }"
      severity="secondary"
      variant="text"
      rounded
      aria-haspopup="dialog"
      :aria-expanded="open"
      :aria-label="
        unread > 0 ? t('messages.bell', { n: unread }) : t('messages.bellNone')
      "
      @click="panel?.toggle($event)">
      <i
        class="bell-icon pi pi-bell"
        aria-hidden="true"
        :data-ringing="ringing || undefined"
        @animationend="ringing = false"></i>
    </Button>
    <Transition name="fade">
      <span v-if="unread > 0" class="bell-count num" aria-hidden="true">
        <Transition mode="out-in" name="swap">
          <span :key="unread">{{ unread > 99 ? "99+" : unread }}</span>
        </Transition>
      </span>
    </Transition>
  </span>
  <Popover
    ref="panel"
    class="bell-panel"
    :aria-label="t('nav.messages')"
    @hide="open = false"
    @show="
      open = true;
      load();
    ">
    <div class="flex flex-col gap-1">
      <header class="flex gap-2 items-center justify-between pl-3">
        <h2 class="font-semibold text-ink text-sm">{{ t("nav.messages") }}</h2>
        <Button
          size="small"
          variant="text"
          :disabled="unread === 0"
          :label="t('messages.readAll')"
          @click="readAll"></Button>
      </header>
      <Transition mode="out-in" name="fade">
        <p
          v-if="failed"
          key="failed"
          class="py-8 text-center text-ink-muted text-sm">
          {{ t("messages.loadFailed") }}
        </p>
        <div
          v-else-if="messages === null"
          key="loading"
          class="flex flex-col gap-2 p-2"
          role="status"
          :aria-label="t('messages.loading')">
          <Skeleton v-for="i in 3" :key="i" height="3rem" />
        </div>
        <p
          v-else-if="messages.length === 0"
          key="empty"
          class="py-8 text-center text-ink-muted text-sm">
          {{ t("messages.empty") }}
        </p>
        <ul v-else key="list" class="bell-list">
          <li v-for="m in messages" :key="m.uuid">
            <MessageItem compact :message="m" @open="onOpen(m)" />
          </li>
        </ul>
      </Transition>
      <Button
        class="w-full"
        severity="secondary"
        size="small"
        variant="text"
        :label="t('messages.viewAll')"
        @click="
          panel?.hide();
          router.push('/dashboard/messages');
        "></Button>
    </div>
  </Popover>
</template>

<style scoped>
.bell {
  position: relative;
  display: inline-flex;
}
.bell-count {
  position: absolute;
  top: 0.125rem;
  left: 1.25rem;
  min-width: 1.0625rem;
  padding: 0 0.25rem;
  border-radius: 999px;
  font-size: 0.625rem;
  font-weight: 700;
  line-height: 1.0625rem;
  text-align: center;
  color: var(--accent-ink);
  background: var(--accent);
  pointer-events: none;
}
.bell-count > span {
  display: inline-block;
}
.bell-icon {
  transform-origin: 50% 10%;
}
.bell-icon[data-ringing] {
  animation: ring var(--dur-slow) var(--ease-out);
}
@keyframes ring {
  25% {
    transform: rotate(16deg);
  }
  50% {
    transform: rotate(-12deg);
  }
  75% {
    transform: rotate(6deg);
  }
}
.bell-list {
  max-height: min(26rem, 60dvh);
  overflow-y: auto;
}
:global(.bell-panel.p-popover) {
  width: min(24rem, calc(100vw - 1.5rem));
}
</style>
