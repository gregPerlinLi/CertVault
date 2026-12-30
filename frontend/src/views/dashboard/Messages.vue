<script setup lang="ts">
// All messages. They only tell; what they are about is dealt with on its own page
import type { MessageCategory, MessageDTO } from "@api/types";
import { withdrawAnnouncement } from "@api/superadmin/announcement";
import { getMessages } from "@api/user/message";
import AnnouncementDlg from "@comps/message/AnnouncementDlg.vue";
import { useConfirm } from "primevue/useconfirm";

/* Services */
const router = useRouter();
const confirm = useConfirm();
const { t } = useI18n();
const { success, error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();
const { isSuperadmin } = useUserStore();
const { unread, refresh, markRead, markAllRead, remove } = useMessages();
const { target } = useMessageText();

/* Reactive */
const list = reactive({
  data: null as MessageDTO[] | null,
  total: 0,
  first: 0,
  rows: 10,
  unread: false,
  category: null as MessageCategory | null,
  loading: false
});
const busyRow = ref<string | null>(null);
const readingAll = ref(false);
const announcing = ref(false);

/* Computed */
const filterOptions = computed(() => [
  { value: false, label: t("messages.filterAll") },
  { value: true, label: t("messages.filterUnread") }
]);
const categoryOptions = computed(() =>
  (["REQUEST", "EXPIRY", "ACCOUNT", "CA", "ANNOUNCEMENT"] as const).map(
    (value) => ({ value, label: t(`messages.categories.${value}`) })
  )
);
const filtered = computed(() => list.unread || list.category !== null);

/* Actions */
let latest = 0;
const loadMessages = async () => {
  const own = ++latest;
  list.loading = true;
  try {
    const page = await getMessages({
      unread: list.unread,
      category: list.category ?? undefined,
      page: Math.floor(list.first / list.rows) + 1,
      limit: list.rows,
      abort: { signal: getSignal() }
    });
    if (own !== latest) {
      return;
    }
    list.total = page.total;
    list.data = page.list ?? [];
    if (list.data.length === 0 && list.first > 0) {
      // The last one of this page is gone
      list.first = Math.max(0, list.first - list.rows);
    }
  } catch (err: unknown) {
    if (own !== latest) {
      return;
    }
    if (isActive.value) {
      list.data ??= [];
      error((err as Error).message, t("messages.loadFailed"));
    }
  }
  list.loading = false;
};
const reload = () => Promise.all([loadMessages(), refresh()]);

const read = (m: MessageDTO) => {
  if (!m.read) {
    m.read = true;
    markRead([m]).catch((err: unknown) => {
      m.read = false;
      error((err as Error).message, t("messages.failed"));
    });
  }
};
const open = (m: MessageDTO) => {
  read(m);
  const to = target(m);
  if (to) {
    void router.push(to);
  }
};
const readAll = async () => {
  readingAll.value = true;
  try {
    await markAllRead();
    await loadMessages();
  } catch (err: unknown) {
    error((err as Error).message, t("messages.failed"));
  }
  readingAll.value = false;
};
const tryRemove = async (m: MessageDTO) => {
  busyRow.value = m.uuid;
  try {
    await remove(m);
    await loadMessages();
  } catch (err: unknown) {
    error((err as Error).message, t("messages.failed"));
  }
  busyRow.value = null;
};
const tryWithdraw = (m: MessageDTO) =>
  confirm.require({
    header: t("messages.withdraw"),
    message: t("messages.withdrawMessage"),
    icon: "pi pi-undo",
    modal: true,
    acceptProps: { severity: "danger", label: t("messages.withdraw") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      busyRow.value = m.uuid;
      try {
        await withdrawAnnouncement({ uuid: m.refId! });
        success(t("messages.withdrawn"));
      } catch (err: unknown) {
        error((err as Error).message, t("messages.failed"));
      }
      await reload();
      busyRow.value = null;
    }
  });

/* Watches */
watch(() => [list.first, list.rows], loadMessages);
watch(
  () => [list.unread, list.category],
  () => (list.first === 0 ? loadMessages() : (list.first = 0))
);
watch(unread, (now, before) => {
  if (now > before) {
    void loadMessages();
  }
});
onMounted(loadMessages);
</script>

<template>
  <Island
    class="rise"
    :description="t('messages.allDesc')"
    :padded="false"
    :title="t('messages.all')">
    <template v-if="isSuperadmin" #actions>
      <Button
        icon="pi pi-megaphone"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('messages.announce')"
        @click="announcing = true"></Button>
    </template>
    <div class="flex flex-wrap gap-2 items-center pb-3 px-5">
      <SlideSelect
        v-model="list.unread"
        option-label="label"
        option-value="value"
        size="small"
        :allow-empty="false"
        :aria-label="t('messages.all')"
        :options="filterOptions" />
      <FilterSelect
        v-model="list.category"
        :label="t('messages.category')"
        :options="categoryOptions"
        :placeholder="t('messages.anyCategory')" />
      <div class="flex gap-1 items-center ml-auto">
        <Button
          icon="pi pi-check"
          severity="secondary"
          size="small"
          variant="text"
          :disabled="unread === 0"
          :label="t('messages.readAll')"
          :loading="readingAll"
          @click="readAll"></Button>
        <Button
          v-tooltip.bottom="t('common.refresh')"
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="text"
          rounded
          :aria-label="t('common.refresh')"
          :loading="list.loading"
          @click="reload"></Button>
      </div>
    </div>
    <Transition mode="out-in" name="fade">
      <div
        v-if="list.data === null"
        key="loading"
        class="flex flex-col gap-2 pb-5 px-5"
        role="status"
        :aria-label="t('messages.loading')">
        <Skeleton v-for="i in 4" :key="i" height="3.5rem" />
      </div>
      <p
        v-else-if="list.data.length === 0"
        key="empty"
        class="pb-10 pt-6 text-center text-ink-muted text-sm">
        {{ t(filtered ? "messages.emptyFilter" : "messages.empty") }}
      </p>
      <TransitionGroup
        v-else
        key="list"
        class="messages relative"
        name="list"
        tag="ul"
        :aria-busy="list.loading"
        :data-loading="list.loading || undefined">
        <li v-for="m in list.data" :key="m.uuid">
          <MessageItem :message="m" @open="open(m)">
            <template #actions>
              <OperationButton
                v-if="!m.read"
                icon="pi-check"
                :label="t('messages.markRead')"
                @click="read(m)" />
              <OperationButton
                v-if="isSuperadmin && m.kind === 'ANNOUNCEMENT'"
                icon="pi-undo"
                severity="danger"
                :label="t('messages.withdraw')"
                @click="tryWithdraw(m)" />
              <OperationButton
                icon="pi-trash"
                severity="danger"
                :label="t('messages.remove')"
                :loading="busyRow === m.uuid"
                @click="tryRemove(m)" />
            </template>
          </MessageItem>
        </li>
      </TransitionGroup>
    </Transition>
    <Paginator
      v-if="list.total > list.rows"
      v-model:first="list.first"
      v-model:rows="list.rows"
      :total-records="list.total" />
  </Island>

  <AnnouncementDlg v-model:visible="announcing" @success="reload" />
</template>

<style scoped>
.messages {
  border-top: 1px solid var(--hairline);
  transition: opacity var(--dur-fast) ease;
}
.messages[data-loading] {
  opacity: 0.6;
}
.messages > li + li {
  border-top: 1px solid var(--hairline);
}
</style>
