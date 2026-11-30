<script setup lang="ts">
import type { ApiTokenDTO, ApiTokenScope } from "@/api/types";
import {
  createApiToken,
  getApiTokens,
  revokeApiToken
} from "@/api/user/token";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();

/* Services */
const confirm = useConfirm();
const { success, info, warn, error, remove } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Stores */
const { isAdmin, isSuperadmin } = useUserStore();

/* Reactive */
const data = ref<ApiTokenDTO[]>([]);
const loading = ref(false);
const createVisible = ref(false);
const creating = ref(false);
const createdToken = ref<string | null>(null);
const form = reactive({
  name: "",
  scopes: ["read"] as ApiTokenScope[],
  expiresInDays: 90
});

/* Constants */
const expiryOptions = [
  { label: "7 days", value: 7 },
  { label: "30 days", value: 30 },
  { label: "90 days", value: 90 },
  { label: "1 year", value: 365 },
  { label: "No expiration", value: 0 }
];
const scopeOptions = computed(() =>
  [
    {
      value: "read" as ApiTokenScope,
      label: "read",
      description: "Read-only access (GET requests)"
    },
    {
      value: "write" as ApiTokenScope,
      label: "write",
      description: "Create, modify and delete resources"
    },
    {
      value: "admin" as ApiTokenScope,
      label: "admin",
      description: "Use your admin privileges"
    }
  ].filter((s) => s.value !== "admin" || isAdmin.value || isSuperadmin.value)
);

/* Actions */
const fmtTime = (t: string | null, fallback = "Never") =>
  t === null
    ? fallback
    : new Date(t).toLocaleString(undefined, {
        year: "numeric",
        month: "2-digit",
        day: "2-digit",
        hour: "2-digit",
        minute: "2-digit"
      });
const status = (t: ApiTokenDTO) => {
  if (t.revoked) {
    return { label: "Revoked", severity: "secondary" };
  }
  if (t.expiresAt !== null && new Date(t.expiresAt) < new Date()) {
    return { label: "Expired", severity: "warn" };
  }
  return { label: "Active", severity: "success" };
};
const refresh = async () => {
  loading.value = true;
  data.value = [];
  try {
    const page = await getApiTokens({
      page: 1,
      limit: 50,
      abort: { signal: getSignal() }
    });
    if (isActive.value) {
      data.value = page.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, "Fail to Fetch API Tokens");
    }
  }
  loading.value = false;
};
const openCreate = () => {
  form.name = "";
  form.scopes = ["read"];
  form.expiresInDays = 90;
  createdToken.value = null;
  createVisible.value = true;
};
const submitCreate = async () => {
  if (form.name.length === 0) {
    warn("Token name is required");
    return;
  }
  if (form.scopes.length === 0) {
    warn("Select at least one scope");
    return;
  }
  creating.value = true;
  try {
    const created = await createApiToken({
      name: form.name,
      scopes: form.scopes,
      expiresInDays: form.expiresInDays,
      abort: { timeout: 20000 }
    });
    createdToken.value = created.token;
    refresh();
  } catch (err: unknown) {
    error((err as Error).message, "Fail to Create API Token");
  }
  creating.value = false;
};
const copyToken = async () => {
  if (createdToken.value === null) {
    return;
  }
  try {
    await navigator.clipboard.writeText(createdToken.value);
    success("Copied to clipboard");
  } catch {
    warn("Copy failed, please copy the token manually");
  }
};
const tryRevoke = (t: ApiTokenDTO) =>
  confirm.require({
    header: "Revoke API Token",
    message: `Are you sure to revoke "${t.name}"? Anything using it will stop working.`,
    icon: "pi pi-exclamation-triangle",
    modal: true,
    acceptProps: { severity: "danger" },
    rejectProps: { severity: "secondary", variant: "outlined" },
    accept: async () => {
      const msg = info("Revoking");
      try {
        await revokeApiToken({ uuid: t.uuid });
        success("Successfully revoked");
      } catch (err: unknown) {
        error((err as Error).message, "Fail to Revoke API Token");
      }
      remove(msg);
      refresh();
    }
  });

/* Exposes */
defineExpose({ refresh });
</script>

<template>
  <AsyncDataTable
    data-key="uuid"
    size="small"
    :loading="loading"
    :pt="{ header: { class: 'flex gap-4' } }"
    :row-hover="data.length > 0"
    :value="data"
    scrollable>
    <template #header>
      <Button
        icon="pi pi-refresh"
        label="Refresh"
        severity="info"
        size="small"
        @click="refresh"></Button>
      <Button
        icon="pi pi-plus"
        label="New Token"
        size="small"
        @click="openCreate"></Button>
    </template>
    <template #empty>
      <span class="text-neutral-500">
        No API tokens. Create one to use the CertVault CLI or automation.
      </span>
    </template>
    <Column class="whitespace-nowrap" field="name" header="Name" />
    <Column header="Token">
      <template #body="{ data }">
        <code class="whitespace-nowrap">{{ data.tokenPrefix }}…</code>
      </template>
    </Column>
    <Column header="Scopes">
      <template #body="{ data }">
        <div class="flex gap-1">
          <Badge
            v-for="s in data.scopes"
            :key="s"
            :severity="s === 'admin' ? 'danger' : s === 'write' ? 'warn' : 'info'"
            :value="s" />
        </div>
      </template>
    </Column>
    <Column header="Status">
      <template #body="{ data }">
        <Badge
          :severity="status(data).severity"
          :value="status(data).label" />
      </template>
    </Column>
    <Column class="whitespace-nowrap" header="Created">
      <template #body="{ data }">{{ fmtTime(data.createdAt) }}</template>
    </Column>
    <Column class="whitespace-nowrap" header="Expires">
      <template #body="{ data }">{{ fmtTime(data.expiresAt) }}</template>
    </Column>
    <Column class="whitespace-nowrap" header="Last Used">
      <template #body="{ data }">{{ fmtTime(data.lastUsedAt) }}</template>
    </Column>
    <Column class="w-0">
      <template #body="{ data }">
        <Button
          v-if="!data.revoked"
          icon="pi pi-trash"
          severity="danger"
          size="small"
          variant="text"
          v-tooltip.left="'Revoke'"
          @click="tryRevoke(data)"></Button>
      </template>
    </Column>
  </AsyncDataTable>

  <Dialog
    v-model:visible="createVisible"
    class="w-[32rem]"
    header="New API Token"
    :closable="createdToken !== null"
    modal>
    <!-- Created: show the token once -->
    <div v-if="createdToken !== null" class="flex flex-col gap-4">
      <p class="text-sm">
        Copy the token now. It will not be shown again.
      </p>
      <div class="flex gap-2">
        <InputText class="font-mono w-full" readonly :value="createdToken" />
        <Button icon="pi pi-copy" severity="secondary" @click="copyToken" />
      </div>
      <div class="flex justify-end">
        <Button label="Done" size="small" @click="createVisible = false" />
      </div>
    </div>

    <!-- Create form -->
    <form v-else class="flex flex-col gap-4" @submit.prevent="submitCreate">
      <div class="flex flex-col gap-2">
        <label class="text-sm" for="api-token-name">Name</label>
        <InputText
          id="api-token-name"
          v-model.trim="form.name"
          maxlength="100"
          placeholder="e.g. CI pipeline"
          :disabled="creating" />
      </div>
      <div class="flex flex-col gap-2">
        <span class="text-sm">Scopes</span>
        <div
          v-for="opt in scopeOptions"
          :key="opt.value"
          class="flex gap-2 items-center">
          <Checkbox
            v-model="form.scopes"
            :input-id="`api-token-scope-${opt.value}`"
            :value="opt.value"
            :disabled="creating" />
          <label :for="`api-token-scope-${opt.value}`">
            <code>{{ opt.label }}</code>
            <span class="ml-2 text-neutral-500 text-sm">{{
              opt.description
            }}</span>
          </label>
        </div>
      </div>
      <div class="flex flex-col gap-2">
        <span class="text-sm">Expiration</span>
        <Select
          v-model="form.expiresInDays"
          option-label="label"
          option-value="value"
          :disabled="creating"
          :options="expiryOptions" />
      </div>
      <div class="flex justify-end gap-2">
        <Button
          label="Cancel"
          severity="secondary"
          size="small"
          type="button"
          :disabled="creating"
          @click="createVisible = false"></Button>
        <Button
          label="Create"
          size="small"
          type="submit"
          :loading="creating"></Button>
      </div>
    </form>
  </Dialog>
</template>
