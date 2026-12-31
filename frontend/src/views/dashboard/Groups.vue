<script setup lang="ts">
// User groups: the role each grants, and where its members come from
import type { ComponentPublicInstance } from "vue";
import type { GroupDTO } from "@api/types";
import { deleteGroup, getGroups } from "@api/superadmin/group";
import GroupDlg from "@comps/dialog/group/GroupDlg.vue";
import GroupMembersDlg from "@comps/dialog/group/GroupMembersDlg.vue";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("table");

/* Services */
const confirm = useConfirm();
const { t, fmtNumber } = useI18n();
const { success, error } = useNotify();
const { roleName } = useUserStore();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
const table = reactive({
  data: [] as GroupDTO[],
  total: 0,
  first: 0,
  rows: 10,
  keyword: "",
  loading: false
});
const busyRow = ref<string | null>(null);
const target = ref<GroupDTO>();
const editing = ref(false);
const showMembers = ref(false);

usePageMotion({
  target: () => refTable.value?.$el,
  first: () => table.first,
  rows: () => table.rows,
  data: () => table.data,
  loading: () => table.loading
});

/* Actions */
const refresh = async () => {
  table.loading = true;
  try {
    const page = await getGroups({
      keyword: table.keyword || undefined,
      page: Math.floor(table.first / table.rows) + 1,
      limit: table.rows,
      abort: { signal: getSignal() }
    });
    table.total = page.total;
    table.data = page.list ?? [];
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("groups.loadFailed"));
    }
  }
  table.loading = false;
};
const edit = (g?: GroupDTO) => {
  target.value = g;
  editing.value = true;
};
const openMembers = (g: GroupDTO) => {
  target.value = g;
  showMembers.value = true;
};
const tryDelete = (g: GroupDTO) =>
  confirm.require({
    header: t("groups.delete"),
    message: t(g.role ? "groups.deleteWithRole" : "groups.deleteMessage", {
      name: g.name,
      role: roleName(g.role)
    }),
    icon: "pi pi-trash",
    modal: true,
    acceptProps: { severity: "danger", label: t("common.delete") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      busyRow.value = g.uuid;
      try {
        await deleteGroup(g.uuid);
        success(t("groups.deleted"));
      } catch (err: unknown) {
        error((err as Error).message, t("groups.deleteFailed"), 8000);
      }
      await refresh();
      busyRow.value = null;
    }
  });

/* Watches */
watch(() => [table.first, table.rows], refresh);
watchDebounced(
  () => table.keyword,
  () => (table.first === 0 ? refresh() : (table.first = 0)),
  { debounce: 400 }
);
onMounted(refresh);
</script>

<template>
  <Island
    class="rise"
    :description="t('groups.intro')"
    :padded="false"
    :title="t('nav.groups')">
    <template #actions>
      <Button
        icon="pi pi-plus"
        :label="t('groups.create')"
        @click="edit()"></Button>
    </template>
    <AsyncDataTable
      ref="table"
      v-model:first="table.first"
      v-model:rows="table.rows"
      data-key="uuid"
      lazy
      scrollable
      :loading="table.loading"
      :paginator="table.total > table.rows"
      :row-hover="table.data.length > 0"
      :total-records="table.total"
      :value="table.data">
      <template #header>
        <div class="flex gap-2 items-center justify-between">
          <IconField class="w-full sm:w-60">
            <InputIcon class="pi pi-search" />
            <InputText
              v-model.trim="table.keyword"
              class="w-full"
              size="small"
              :aria-label="t('common.search')"
              :placeholder="t('groups.search')" />
          </IconField>
          <Button
            v-tooltip.bottom="t('common.refresh')"
            icon="pi pi-refresh"
            severity="secondary"
            size="small"
            variant="text"
            rounded
            :aria-label="t('common.refresh')"
            :loading="table.loading"
            @click="refresh"></Button>
        </div>
      </template>
      <template #empty>
        <p class="py-10 text-center text-ink-muted text-sm">
          {{ t(table.keyword ? "groups.noMatch" : "groups.empty") }}
        </p>
      </template>
      <Column :header="t('groups.name')">
        <template #body="{ data }">
          <p class="font-medium max-w-80 text-ink truncate" :title="data.name">
            {{ data.name }}
          </p>
          <p
            v-if="data.description"
            class="max-w-80 text-ink-muted text-xs truncate"
            :title="data.description">
            {{ data.description }}
          </p>
          <div v-if="data.role" class="md:hidden mt-1.5">
            <StatusPill
              :label="roleName(data.role) ?? ''"
              :tone="data.role === 3 ? 'danger' : 'accent'" />
          </div>
        </template>
      </Column>
      <Column
        :header="t('groups.role')"
        :pt="{
          headerCell: { class: 'hidden md:table-cell' },
          bodyCell: { class: 'hidden md:table-cell' }
        }">
        <template #body="{ data }">
          <StatusPill
            v-if="data.role"
            :label="roleName(data.role) ?? ''"
            :tone="data.role === 3 ? 'danger' : 'accent'" />
          <span v-else class="text-ink-faint text-sm">{{
            t("groups.noRole")
          }}</span>
        </template>
      </Column>
      <Column
        :header="t('groups.mappings')"
        :pt="{
          headerCell: { class: 'hidden lg:table-cell' },
          bodyCell: { class: 'hidden lg:table-cell' }
        }">
        <template #body="{ data }: { data: GroupDTO }">
          <p
            v-for="m in data.mappings.slice(0, 2)"
            :key="`${m.provider}:${m.name}`"
            class="max-w-72 text-ink-muted text-xs truncate"
            :title="`${m.provider}: ${m.name}`">
            {{ m.provider }} · <span class="font-code">{{ m.name }}</span>
          </p>
          <p v-if="data.mappings.length > 2" class="text-ink-faint text-xs">
            {{ t("groups.moreMappings", { n: data.mappings.length - 2 }) }}
          </p>
          <span
            v-if="data.mappings.length === 0"
            class="text-ink-faint text-sm">
            —
          </span>
        </template>
      </Column>
      <Column :header="t('groups.members')">
        <template #body="{ data }">
          <Button
            class="num"
            icon="pi pi-users"
            severity="secondary"
            size="small"
            variant="text"
            :aria-label="`${t('groups.members')}: ${data.members}`"
            :label="fmtNumber(data.members)"
            @click="openMembers(data)"></Button>
        </template>
      </Column>
      <Column :pt="{ bodyCell: { class: 'w-0' } }">
        <template #body="{ data }">
          <div class="flex gap-1 items-center justify-end">
            <OperationButton
              icon="pi-pencil"
              :label="t('groups.edit')"
              @click="edit(data)" />
            <OperationButton
              icon="pi-trash"
              severity="danger"
              :label="t('groups.delete')"
              :loading="busyRow === data.uuid"
              @click="tryDelete(data)" />
          </div>
        </template>
      </Column>
    </AsyncDataTable>
  </Island>

  <GroupDlg v-model:visible="editing" :group="target" @saved="refresh" />
  <GroupMembersDlg
    v-model:visible="showMembers"
    :group="target"
    @changed="refresh" />
</template>
