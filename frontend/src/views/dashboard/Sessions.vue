<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type {
  ApiTokenDTO,
  ApiTokenOrderBy,
  ApiTokenStatus,
  LoginRecordDTO
} from "@api/types";
import type { GetAllUsrsLoginRecsParams } from "@api/superadmin/user";
import {
  forceLogoutAnySession,
  forceLogoutUsr,
  getAllUsrsLoginRecs
} from "@api/superadmin/user";
import { getAllApiTokens, revokeAnyApiToken } from "@api/superadmin/token";
import { parseIpRegion } from "@utils/index";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refSessTable = useTemplateRef<ComponentPublicInstance>("sess-table");
const refOAuthAppTbl = useTemplateRef("oauth-app-tbl");
const refTokTable = useTemplateRef<ComponentPublicInstance>("tok-table");

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime, fmtNumber } = useI18n();
const { success, info, error, remove } = useNotify();

/* Stores */
const { username } = useUserStore();

/* Guards */
const sessGuard = useAsyncGuard();
const tokGuard = useAsyncGuard();

/* Sessions */
/** Row action in progress, "<action>:<id>" */
const busyRow = ref<string | null>(null);

const sess = reactive({
  data: [] as LoginRecordDTO[],
  total: 0,
  first: 0,
  rows: 10,
  keyword: "",
  status: -1 as -1 | 0 | 1,
  loading: false
});
const statusOptions = computed(() => [
  { value: -1, label: t("sessionsAdmin.statusAll") },
  { value: 1, label: t("sessionsAdmin.statusOnline") },
  { value: 0, label: t("sessionsAdmin.statusOffline") }
]);
const sessSort = useTableSort<
  NonNullable<GetAllUsrsLoginRecsParams["orderBy"]>
>({ orderBy: "loginTime", isAsc: false });
const refreshSess = async () => {
  sess.loading = true;
  try {
    const page = await getAllUsrsLoginRecs({
      page: Math.floor(sess.first / sess.rows) + 1,
      limit: sess.rows,
      keyword: sess.keyword || undefined,
      status: sess.status,
      ...sessSort.sortParams.value,
      abort: { signal: sessGuard.getSignal() }
    });
    sess.total = page.total;
    sess.data = page.list ?? [];
  } catch (err: unknown) {
    if (sessGuard.isActive.value) {
      error((err as Error).message, t("sessionsAdmin.fetchSessionsFailed"));
    }
  }
  sess.loading = false;
};
watch(() => [sess.first, sess.rows], refreshSess);
watch(
  () => [sess.status, sessSort.sortParams.value],
  () => (sess.first === 0 ? refreshSess() : (sess.first = 0))
);
watchDebounced(
  () => sess.keyword,
  () => (sess.first === 0 ? refreshSess() : (sess.first = 0)),
  { debounce: 500 }
);
const trySignOut = (rec: LoginRecordDTO) =>
  confirm.require({
    header: t("sessionsAdmin.signOutHeader"),
    message: t("sessionsAdmin.signOutMessage", { name: rec.username }),
    icon: "pi pi-sign-out",
    modal: true,
    acceptProps: { severity: "danger", label: t("sessionsAdmin.signOut") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("sessionsAdmin.signOutProgress"));
      busyRow.value = `user:${rec.uuid}`;
      try {
        await forceLogoutUsr({ username: rec.username });
        success(t("sessionsAdmin.signOutDone"));
      } catch (err: unknown) {
        error((err as Error).message, t("sessionsAdmin.signOutFailed"));
      }
      remove(msg);
      await refreshSess();
      busyRow.value = null;
    }
  });

const tryEndSession = (rec: LoginRecordDTO) =>
  confirm.require({
    header: t("sessionsAdmin.endSessionHeader"),
    message: t("sessionsAdmin.endSessionMessage", { name: rec.username }),
    icon: "pi pi-sign-out",
    modal: true,
    acceptProps: { severity: "danger", label: t("sessionsAdmin.endSession") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("sessionsAdmin.signOutProgress"));
      busyRow.value = `session:${rec.uuid}`;
      try {
        await forceLogoutAnySession({ uuid: rec.uuid });
        success(t("sessionsAdmin.endSessionDone"));
      } catch (err: unknown) {
        error((err as Error).message, t("sessionsAdmin.signOutFailed"));
      }
      remove(msg);
      await refreshSess();
      busyRow.value = null;
    }
  });

/* Tokens */
const tok = reactive({
  data: [] as ApiTokenDTO[],
  total: 0,
  first: 0,
  rows: 10,
  keyword: "",
  status: null as ApiTokenStatus | null,
  loading: false
});
const tokSort = useTableSort<ApiTokenOrderBy>({
  orderBy: "createdAt",
  isAsc: false
});
const tokStatusOptions = computed(() =>
  (["active", "expired", "revoked"] as const).map((value) => ({
    value,
    label: t(`filter.${value}`)
  }))
);
const refreshTok = async () => {
  tok.loading = true;
  try {
    const page = await getAllApiTokens({
      page: Math.floor(tok.first / tok.rows) + 1,
      limit: tok.rows,
      keyword: tok.keyword || undefined,
      status: tok.status ?? undefined,
      ...tokSort.sortParams.value,
      abort: { signal: tokGuard.getSignal() }
    });
    tok.total = page.total;
    tok.data = page.list ?? [];
  } catch (err: unknown) {
    tok.total = 0;
    tok.data = [];
    if (tokGuard.isActive.value) {
      error((err as Error).message, t("sessionsAdmin.fetchTokensFailed"));
    }
  }
  tok.loading = false;
};
const tokToFirstPage = () => (tok.first === 0 ? refreshTok() : (tok.first = 0));
watch(() => [tok.first, tok.rows], refreshTok);
watch(() => [tok.status, tokSort.sortParams.value], tokToFirstPage);
watchDebounced(() => tok.keyword, tokToFirstPage, { debounce: 500 });
const tokStatus = (tk: ApiTokenDTO) => {
  if (tk.revoked) {
    return { label: t("tokens.revoked"), tone: "muted" as const };
  }
  if (tk.expiresAt !== null && new Date(tk.expiresAt) < new Date()) {
    return { label: t("tokens.expired"), tone: "warn" as const };
  }
  return { label: t("tokens.active"), tone: "success" as const };
};
const tryRevoke = (tk: ApiTokenDTO) =>
  confirm.require({
    header: t("tokens.revokeHeader"),
    message: t("tokens.revokeMessage", { name: tk.name }),
    icon: "pi pi-key",
    modal: true,
    acceptProps: { severity: "danger", label: t("tokens.revoke") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("tokens.revokeProgress"));
      busyRow.value = `token:${tk.uuid}`;
      try {
        await revokeAnyApiToken({ uuid: tk.uuid });
        success(t("tokens.revokeDone"));
      } catch (err: unknown) {
        error((err as Error).message, t("tokens.revokeFailed"));
      }
      remove(msg);
      await refreshTok();
      busyRow.value = null;
    }
  });

usePageMotion({
  target: () => refSessTable.value?.$el,
  first: () => sess.first,
  rows: () => sess.rows,
  data: () => sess.data,
  loading: () => sess.loading
});
usePageMotion({
  target: () => refTokTable.value?.$el,
  first: () => tok.first,
  rows: () => tok.rows,
  data: () => tok.data,
  loading: () => tok.loading
});

/* Hooks */
onMounted(() => {
  refreshSess();
  refreshTok();
  refOAuthAppTbl.value?.refresh();
});
</script>

<template>
  <div class="flex flex-col gap-4">
    <!-- Sign-in records -->
    <Island
      class="rise"
      :description="t('sessionsAdmin.sessionsDesc')"
      :padded="false"
      :title="t('sessionsAdmin.sessionsTitle')">
      <AsyncDataTable
        class="reveal"
        v-model:first="sess.first"
        ref="sess-table"
        v-model:rows="sess.rows"
        v-model:sort-field="sessSort.sortField.value"
        v-model:sort-order="sessSort.sortOrder.value"
        data-key="uuid"
        :loading="sess.loading"
        :row-hover="sess.data.length > 0"
        :rows-per-page-options="[10, 20, 50]"
        :total-records="sess.total"
        :value="sess.data"
        lazy
        paginator
        removable-sort
        scrollable>
        <template #header>
          <div class="flex flex-wrap gap-3 items-center">
            <Button
              v-tooltip.bottom="t('common.refresh')"
              icon="pi pi-refresh"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="t('common.refresh')"
              :loading="sess.loading"
              @click="refreshSess"></Button>
            <p class="mr-auto text-ink-muted text-sm">
              <Transition mode="out-in" name="swap">
                <span :key="sess.total">{{
                  t("sessionsAdmin.total", { n: fmtNumber(sess.total) })
                }}</span>
              </Transition>
            </p>
            <SlideSelect
              v-model="sess.status"
              option-label="label"
              option-value="value"
              size="small"
              :allow-empty="false"
              :aria-label="t('tokens.status')"
              :options="statusOptions" />
            <IconField class="w-full sm:w-56">
              <InputIcon class="pi pi-search" />
              <InputText
                v-model.trim="sess.keyword"
                class="w-full"
                size="small"
                :aria-label="t('sessionsAdmin.searchUser')"
                :placeholder="t('sessionsAdmin.searchUser')" />
            </IconField>
          </div>
        </template>
        <template #empty>
          <p class="py-8 text-center text-ink-muted text-sm">
            {{ t("sessions.empty") }}
          </p>
        </template>
        <Column sort-field="user" :header="t('sessionsAdmin.user')" sortable>
          <template #body="{ data }">
            <p class="font-medium text-ink whitespace-nowrap">
              {{ data.username }}
            </p>
            <p class="md:hidden mt-0.5 num text-ink-faint text-xs">
              {{ fmtDateTime(data.loginTime) }}
            </p>
            <p class="md:hidden text-ink-faint text-xs">
              <span class="font-code">{{ data.ipAddress }}</span> ·
              {{ data.platform }} · {{ data.browser }}
            </p>
          </template>
        </Column>
        <Column sort-field="status" :header="t('tokens.status')" sortable>
          <template #body="{ data }">
            <StatusPill
              dot
              :label="
                data.isCurrentSession
                  ? t('sessions.current')
                  : data.isOnline
                    ? t('sessionsAdmin.online')
                    : t('sessionsAdmin.offline')
              "
              :tone="data.isOnline ? 'success' : 'muted'" />
          </template>
        </Column>
        <Column
          sort-field="loginTime"
          :header="t('sessions.loginTime')"
          sortable
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <span class="num text-ink text-sm whitespace-nowrap">
              {{ fmtDateTime(data.loginTime) }}
            </span>
          </template>
        </Column>
        <Column
          sort-field="ip"
          :header="t('sessions.ip')"
          sortable
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <p class="font-code text-ink text-sm whitespace-nowrap">
              {{ data.ipAddress }}
            </p>
            <p
              class="max-w-64 text-ink-faint text-xs truncate"
              :title="parseIpRegion(data)">
              {{ parseIpRegion(data) }}
            </p>
          </template>
        </Column>
        <Column
          sort-field="platform"
          :header="t('sessions.platform')"
          sortable
          :pt="{
            headerCell: { class: 'hidden lg:table-cell' },
            bodyCell: { class: 'hidden lg:table-cell' }
          }">
          <template #body="{ data }">
            <p class="text-ink text-sm whitespace-nowrap">
              {{ data.platform }}
            </p>
            <p class="text-ink-faint text-xs whitespace-nowrap">
              {{ data.os }} · {{ data.browser }}
            </p>
          </template>
        </Column>
        <Column :pt="{ bodyCell: { class: 'w-0' } }">
          <template #body="{ data }">
            <div class="flex justify-end">
              <OperationButton
                v-if="data.isOnline && !data.isCurrentSession"
                icon="pi-times-circle"
                severity="danger"
                :label="t('sessionsAdmin.endSession')"
                :loading="busyRow === `session:${data.uuid}`"
                @click="tryEndSession(data)" />
              <OperationButton
                v-if="data.isOnline && data.username !== username"
                icon="pi-sign-out"
                severity="danger"
                :label="t('sessionsAdmin.signOut')"
                :loading="busyRow === `user:${data.uuid}`"
                @click="trySignOut(data)" />
            </div>
          </template>
        </Column>
      </AsyncDataTable>
    </Island>

    <!-- API tokens -->
    <Island
      class="rise"
      style="--i: 1"
      :description="t('sessionsAdmin.tokensDesc')"
      :padded="false"
      :title="t('sessionsAdmin.tokensTitle')">
      <AsyncDataTable
        class="reveal"
        v-model:first="tok.first"
        ref="tok-table"
        v-model:rows="tok.rows"
        v-model:sort-field="tokSort.sortField.value"
        v-model:sort-order="tokSort.sortOrder.value"
        data-key="uuid"
        :loading="tok.loading"
        :row-class="(d: ApiTokenDTO) => (d.revoked ? 'row-muted' : '')"
        :row-hover="tok.data.length > 0"
        :rows-per-page-options="[10, 20, 50]"
        :total-records="tok.total"
        :value="tok.data"
        lazy
        paginator
        removable-sort
        scrollable>
        <template #header>
          <div class="flex flex-wrap gap-3 items-center">
            <Button
              v-tooltip.bottom="t('common.refresh')"
              icon="pi pi-refresh"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="t('common.refresh')"
              :loading="tok.loading"
              @click="refreshTok"></Button>
            <p class="mr-auto text-ink-muted text-sm">
              <Transition mode="out-in" name="swap">
                <span :key="tok.total">{{
                  t("sessionsAdmin.total", { n: fmtNumber(tok.total) })
                }}</span>
              </Transition>
            </p>
            <FilterSelect
              v-model="tok.status"
              :label="t('tokens.status')"
              :options="tokStatusOptions"
              :placeholder="t('filter.anyStatus')" />
            <IconField class="w-full sm:w-64">
              <InputIcon class="pi pi-search" />
              <InputText
                v-model.trim="tok.keyword"
                class="w-full"
                size="small"
                :aria-label="t('sessionsAdmin.searchToken')"
                :placeholder="t('sessionsAdmin.searchToken')" />
            </IconField>
          </div>
        </template>
        <template #empty>
          <p class="py-8 text-center text-ink-muted text-sm">
            {{ t("tokens.empty") }}
          </p>
        </template>
        <Column sort-field="name" :header="t('tokens.name')" sortable>
          <template #body="{ data }">
            <p
              class="font-medium max-w-56 text-ink truncate"
              :title="data.name">
              {{ data.name }}
            </p>
            <code class="font-code text-ink-faint text-xs whitespace-nowrap">
              {{ data.tokenPrefix }}…
            </code>
            <p class="md:hidden mt-0.5 text-ink-muted text-xs">
              {{ t("sessionsAdmin.owner") }}: {{ data.owner }}
            </p>
            <div class="flex flex-wrap gap-1 md:hidden mt-1.5">
              <TokenScopePills
                :permissions="data.permissions"
                :scopes="data.scopes" />
            </div>
          </template>
        </Column>
        <Column
          sort-field="owner"
          :header="t('sessionsAdmin.owner')"
          sortable
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <span class="text-ink text-sm whitespace-nowrap">
              {{ data.owner }}
            </span>
          </template>
        </Column>
        <Column
          sort-field="scopes"
          :header="t('tokens.scopes')"
          sortable
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <div class="flex gap-1">
              <TokenScopePills
                :permissions="data.permissions"
                :scopes="data.scopes" />
            </div>
          </template>
        </Column>
        <Column sort-field="status" :header="t('tokens.status')" sortable>
          <template #body="{ data }">
            <StatusPill
              dot
              :label="tokStatus(data).label"
              :tone="tokStatus(data).tone" />
          </template>
        </Column>
        <Column
          sort-field="expiresAt"
          :header="t('tokens.expires')"
          sortable
          :pt="{
            headerCell: { class: 'hidden lg:table-cell' },
            bodyCell: { class: 'hidden lg:table-cell' }
          }">
          <template #body="{ data }">
            <span class="num text-ink-muted text-sm whitespace-nowrap">
              {{
                data.expiresAt === null
                  ? t("common.never")
                  : fmtDateTime(data.expiresAt)
              }}
            </span>
          </template>
        </Column>
        <Column
          sort-field="lastUsedAt"
          :header="t('tokens.lastUsed')"
          sortable
          :pt="{
            headerCell: { class: 'hidden lg:table-cell' },
            bodyCell: { class: 'hidden lg:table-cell' }
          }">
          <template #body="{ data }">
            <span class="num text-ink-muted text-sm whitespace-nowrap">
              {{
                data.lastUsedAt === null
                  ? t("common.never")
                  : fmtDateTime(data.lastUsedAt)
              }}
            </span>
          </template>
        </Column>
        <Column :pt="{ bodyCell: { class: 'w-0' } }">
          <template #body="{ data }">
            <div class="flex justify-end">
              <OperationButton
                v-if="!data.revoked"
                icon="pi-trash"
                severity="danger"
                :label="t('tokens.revoke')"
                :loading="busyRow === `token:${data.uuid}`"
                @click="tryRevoke(data)" />
            </div>
          </template>
        </Column>
      </AsyncDataTable>
    </Island>

    <!-- Applications authorized through OAuth -->
    <Island
      class="rise"
      style="--i: 2"
      :description="t('oauth.apps.allDesc')"
      :padded="false"
      :title="t('oauth.apps.title')">
      <OAuthAppTbl ref="oauth-app-tbl" scope="all" />
    </Island>
  </div>
</template>
