<script setup lang="ts">
import type { PageVO, UserProfileDTO } from "@/api/types";
import { createMultiUsrs } from "@/api/superadmin/user";
import { parse } from "csv-parse/browser/esm/sync";
import _ from "lodash";

/* Models */
const visible = defineModel<boolean>("visible");

/* Services */
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

// Emits
const emits = defineEmits<{ success: [] }>();

const CSV_ROLES: Record<string, 1 | 2 | 3 | undefined> = {
  user: 1,
  admin: 2,
  superadmin: 3
};

/* Reactive */
const refUsrTbl = useTemplateRef("refUsrTbl");
const busy = ref(false);
const users = ref<any[]>([]);

/* Actions */
const onFileSelected = (ev: Event) => {
  const input = ev.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) {
    return;
  }
  const reader = new FileReader();
  reader.onload = () => {
    try {
      const data: Record<string, string>[] = parse(reader.result as string, {
        bom: true,
        columns: ["username", "displayName", "email", "password", "role"],
        skip_empty_lines: true
      });
      const uniqData = _(data)
        .uniqBy(({ username }: any) => username)
        .uniqBy(({ email }: any) => email)
        .map((row: Record<string, string>) => ({
          ...row,
          role: CSV_ROLES[row.role?.trim().toLowerCase() ?? ""]
        }))
        .filter(({ role }: any) => role !== undefined)
        .value();
      success(t("createUsers.loaded", { n: uniqData.length }));

      users.value = _([...users.value.slice(), ...uniqData])
        .uniqBy(({ username }: any) => username)
        .uniqBy(({ email }: any) => email)
        .value();

      refUsrTbl.value?.refresh();
    } catch (err: unknown) {
      error((err as Error).message, t("createUsers.parseFailed"));
    }
  };
  reader.readAsText(file);
  input.value = "";
};
const clearAll = () => {
  users.value = [];
  refUsrTbl.value?.refresh();
};
const removeUser = (username: string) => {
  users.value = users.value.filter((row: any) => row.username !== username);
  refUsrTbl.value?.refresh();
};
const fetchUsers = ({
  page,
  limit,
  keyword = "",
  role,
  orderBy,
  isAsc
}: {
  page: number;
  limit: number;
  keyword?: string;
  role?: number;
  orderBy: keyof UserProfileDTO;
  isAsc: boolean;
}) => {
  const kw = keyword.toLowerCase();
  const rows = _.orderBy(
    users.value.filter(
      (row) =>
        (role === undefined || row.role === role) &&
        (row.username.toLowerCase().includes(kw) ||
          row.displayName.toLowerCase().includes(kw) ||
          row.email.toLowerCase().includes(kw))
    ),
    [orderBy, "username"],
    [isAsc ? "asc" : "desc", "asc"]
  );
  return {
    total: rows.length,
    list: _.chunk(rows, limit)[page - 1] ?? null
  } satisfies PageVO<UserProfileDTO>;
};
const submit = async () => {
  busy.value = true;
  const msg = info(t("createUsers.progress"));

  try {
    await createMultiUsrs({ list: users.value });
    visible.value = false;
    emits("success");
    success(t("createUsers.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("createUsers.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watches */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    users.value = [];
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-user-plus"
    width="60rem"
    :closable="!busy"
    :subtitle="t('createUsers.subtitle')"
    :title="t('createUsers.title')">
    <div class="flex flex-col gap-4">
      <div class="gap-4 grid grid-cols-1 md:grid-cols-[minmax(0,1fr)_16rem]">
        <!-- Format tips -->
        <div class="px-4 py-3 text-sm well">
          <p class="font-semibold mb-1.5 text-ink">
            {{ t("createUsers.tipsTitle") }}
          </p>
          <ul class="flex flex-col gap-1 list-disc pl-4 text-ink-muted">
            <li>{{ t("createUsers.tip1") }}</li>
            <li>{{ t("createUsers.tip2") }}</li>
            <li>{{ t("createUsers.tip3") }}</li>
            <li>{{ t("createUsers.tip4") }}</li>
          </ul>
          <pre class="font-code mt-2 overflow-x-auto text-ink-faint text-xs">
alice,Alice Chen,alice@example.com,S3cret!,user</pre>
        </div>

        <!-- Upload -->
        <label class="drop">
          <input
            accept=".csv"
            class="sr-only"
            type="file"
            :disabled="busy"
            @change="onFileSelected" />
          <span class="drop-icon"><i class="pi pi-file-import"></i></span>
          <span class="font-semibold text-ink text-sm">
            {{ t("createUsers.append") }}
          </span>
          <span class="font-code text-ink-faint text-xs">.csv</span>
        </label>
      </div>

      <UsrTbl ref="refUsrTbl" :refresh-fn="fetchUsers">
        <template #operations>
          <Column header-class="w-12">
            <template #body="{ data }">
              <div class="flex justify-end">
                <OperationButton
                  icon="pi-times"
                  severity="danger"
                  :label="t('createUsers.remove')"
                  @click="removeUser(data.username)" />
              </div>
            </template>
          </Column>
        </template>
      </UsrTbl>
    </div>

    <template #footer>
      <Button
        class="mr-auto"
        icon="pi pi-trash"
        severity="danger"
        variant="text"
        :disabled="users.length === 0 || busy"
        :label="t('createUsers.clear')"
        @click="clearAll"></Button>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        icon="pi pi-user-plus"
        :disabled="users.length === 0 || busy"
        :label="t('createUsers.submit', { n: users.length })"
        :loading="busy"
        @click="submit"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.drop {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.375rem;
  padding: 1rem;
  border-radius: 18px;
  border: 1.5px dashed color-mix(in srgb, var(--ink-faint), transparent 50%);
  background: var(--well);
  cursor: pointer;
  transition:
    border-color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.drop:hover,
.drop:focus-within {
  border-color: var(--accent);
  background: var(--accent-soft);
}
.drop:focus-within {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
.drop-icon {
  display: grid;
  place-items: center;
  width: 2.25rem;
  height: 2.25rem;
  border-radius: 12px;
  color: var(--accent);
  background: var(--accent-soft);
}
</style>
