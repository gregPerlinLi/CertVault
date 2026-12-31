<script setup lang="ts">
// Members of a group: add users here, remove those added here
import type { GroupDTO, GroupMemberDTO, UserProfileDTO } from "@api/types";
import { getAllUsrInfo } from "@api/admin/user";
import {
  addGroupMembers,
  getGroupMembers,
  removeGroupMembers
} from "@api/superadmin/group";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { group } = defineProps<{ group?: GroupDTO }>();

// Emits
const emit = defineEmits<{ changed: [] }>();

/* Services */
const { t, fmtNumber } = useI18n();
const { success, error } = useNotify();
const { roleName } = useUserStore();
const { isActive, getSignal } = useAsyncGuard();
const uid = useId();

/* Reactive */
const members = ref<GroupMemberDTO[] | null>(null);
const total = ref(0);
const first = ref(0);
const rows = ref(10);
const keyword = ref("");
const loading = ref(false);
const candidates = ref<UserProfileDTO[]>([]);
const chosen = ref<UserProfileDTO[]>([]);
const searching = ref(false);
const adding = ref(false);
const busyRow = ref<string | null>(null);

/* Computed */
const options = computed(() => {
  // Keep the chosen ones while something else is searched
  const names = new Set(chosen.value.map((u) => u.username));
  return [
    ...chosen.value,
    ...candidates.value.filter(
      (u) =>
        !names.has(u.username) &&
        !members.value?.some((m) => m.manual && m.username === u.username)
    )
  ];
});

/* Actions */
let latest = 0;
const load = async () => {
  if (!group) {
    return;
  }
  const own = ++latest;
  loading.value = true;
  try {
    const page = await getGroupMembers({
      uuid: group.uuid,
      keyword: keyword.value || undefined,
      page: Math.floor(first.value / rows.value) + 1,
      limit: rows.value,
      abort: { signal: getSignal() }
    });
    if (own !== latest) {
      return;
    }
    total.value = page.total;
    members.value = page.list ?? [];
    if (members.value.length === 0 && first.value > 0) {
      first.value = Math.max(0, first.value - rows.value);
    }
  } catch (err: unknown) {
    if (own !== latest) {
      return;
    }
    if (isActive.value) {
      members.value ??= [];
      error((err as Error).message, t("groups.membersFailed"));
    }
  }
  loading.value = false;
};
const search = async (value?: string) => {
  searching.value = true;
  try {
    const page = await getAllUsrInfo({
      keyword: value || undefined,
      limit: 50,
      orderBy: "username",
      isAsc: true,
      abort: { signal: getSignal() }
    });
    candidates.value = page.list ?? [];
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("users.fetchFailed"));
    }
  }
  searching.value = false;
};
const searchSoon = useDebounceFn(search, 300);
const add = async () => {
  if (!group || chosen.value.length === 0) {
    return;
  }
  adding.value = true;
  try {
    await addGroupMembers(
      group.uuid,
      chosen.value.map((u) => u.username)
    );
    success(t("groups.memberAdded"));
    chosen.value = [];
    emit("changed");
    await load();
  } catch (err: unknown) {
    error((err as Error).message, t("groups.memberFailed"), 8000);
  }
  adding.value = false;
};
const removeMember = async (m: GroupMemberDTO) => {
  if (!group) {
    return;
  }
  busyRow.value = m.username;
  try {
    await removeGroupMembers(group.uuid, [m.username]);
    success(t("groups.memberRemoved"));
    emit("changed");
    await load();
  } catch (err: unknown) {
    error((err as Error).message, t("groups.memberFailed"), 8000);
  }
  busyRow.value = null;
};

/* Watches */
watch(visible, (open) => {
  if (open) {
    members.value = null;
    total.value = 0;
    first.value = 0;
    keyword.value = "";
    chosen.value = [];
    void load();
    void search();
  }
});
watch([first, rows], load);
watchDebounced(
  keyword,
  () => {
    if (visible.value) {
      void (first.value === 0 ? load() : (first.value = 0));
    }
  },
  { debounce: 300 }
);
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-users"
    width="38rem"
    :closable="!adding"
    :subtitle="group?.name"
    :title="t('groups.members')">
    <div class="flex flex-col gap-4">
      <form
        class="flex flex-col gap-2 sm:flex-row sm:items-end"
        @submit.prevent="add">
        <Field
          class="flex-1"
          :for="`${uid}-add`"
          :hint="group?.role ? t('groups.addHint') : undefined"
          :label="t('groups.addMembers')">
          <MultiSelect
            v-model="chosen"
            class="w-full"
            data-key="username"
            display="chip"
            filter
            option-label="username"
            :disabled="adding"
            :filter-fields="['username', 'displayName', 'email']"
            :filter-placeholder="t('users.searchPlaceholder')"
            :input-id="`${uid}-add`"
            :loading="searching"
            :max-selected-labels="3"
            :options="options"
            :placeholder="t('groups.choose')"
            :selected-items-label="t('common.selected', { n: chosen.length })"
            :selection-limit="100"
            :show-toggle-all="false"
            @filter="searchSoon($event.value)">
            <template #option="{ option }">
              <span class="flex flex-col min-w-0">
                <span class="truncate">{{
                  option.displayName || option.username
                }}</span>
                <span class="text-ink-faint text-xs truncate">
                  <span class="font-code">{{ option.username }}</span> ·
                  {{ option.email }}
                </span>
              </span>
            </template>
          </MultiSelect>
        </Field>
        <Button
          class="shrink-0"
          icon="pi pi-plus"
          type="submit"
          :class="{ 'sm:mb-6': group?.role }"
          :disabled="chosen.length === 0"
          :label="t('groups.add')"
          :loading="adding"></Button>
      </form>

      <div class="flex gap-3 items-center justify-between">
        <p class="text-ink-muted text-sm">
          {{ t("groups.memberCount", { n: fmtNumber(total) }) }}
        </p>
        <IconField class="w-40 sm:w-56">
          <InputIcon class="pi pi-search" />
          <InputText
            v-model.trim="keyword"
            class="w-full"
            size="small"
            :aria-label="t('common.search')"
            :placeholder="t('common.search')" />
        </IconField>
      </div>
      <Transition mode="out-in" name="fade">
        <div
          v-if="members === null"
          key="loading"
          class="flex flex-col gap-2"
          role="status"
          :aria-label="t('groups.membersLoading')">
          <Skeleton v-for="i in 3" :key="i" height="3.25rem" />
        </div>
        <p
          v-else-if="members.length === 0"
          key="empty"
          class="py-6 text-center text-ink-muted text-sm">
          {{ t(keyword ? "users.empty" : "groups.noMembers") }}
        </p>
        <TransitionGroup
          v-else
          key="list"
          class="members relative well"
          name="list"
          tag="ul"
          :aria-busy="loading"
          :data-loading="loading || undefined">
          <li v-for="m in members" :key="m.username">
            <div class="flex-1 min-w-0">
              <p class="flex flex-wrap gap-x-2 gap-y-1 items-center">
                <span
                  class="font-medium max-w-full text-ink text-sm truncate"
                  >{{ m.displayName || m.username }}</span
                >
                <StatusPill
                  v-if="m.role > 1"
                  :label="roleName(m.role) ?? ''"
                  :tone="m.role === 3 ? 'danger' : 'accent'" />
                <StatusPill
                  v-for="p in m.providers"
                  :key="p"
                  tone="muted"
                  :label="t('groups.from', { name: p })" />
              </p>
              <p class="text-ink-faint text-xs truncate">
                <span class="font-code">{{ m.username }}</span> · {{ m.email }}
              </p>
            </div>
            <OperationButton
              icon="pi-times"
              severity="danger"
              :blocked="m.manual ? undefined : t('groups.synced')"
              :label="t('groups.removeMember')"
              :loading="busyRow === m.username"
              @click="removeMember(m)" />
          </li>
        </TransitionGroup>
      </Transition>
      <Paginator
        v-if="total > rows"
        v-model:first="first"
        v-model:rows="rows"
        template="PrevPageLink CurrentPageReport NextPageLink"
        current-page-report-template="{currentPage} / {totalPages}"
        :total-records="total" />
    </div>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="adding"
        :label="t('common.close')"
        @click="visible = false"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.members {
  overflow: hidden;
  transition: opacity var(--dur-fast) ease;
}
.members[data-loading] {
  opacity: 0.6;
}
.members > li {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  padding: 0.5rem 0.75rem 0.5rem 1rem;
}
.members > li + li {
  border-top: 1px solid var(--hairline);
}
</style>
