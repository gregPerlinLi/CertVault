<script setup lang="ts">
// Who asks for access and to what: the user picks the permissions and answers. Used for browser and device sign-in.
import type { ApiTokenPermission, OAuthRequestDTO } from "@api/types";
import { TOKEN_PERMISSIONS, permissionKey } from "@utils/token-permissions";

const { request, busy = null } = defineProps<{
  request: OAuthRequestDTO;
  /** The answer being sent */
  busy?: "approve" | "deny" | null;
}>();
const emits = defineEmits<{
  answer: [approve: boolean, scopes: ApiTokenPermission[]];
}>();

/* Services */
const { t, fmtDateTime } = useI18n();
const { username } = useUserStore();
const uid = useId();

/* Permissions, grouped by what they can do; only the harmless group is selected at first */
type Group = "read" | "write" | "keys" | "admin";
const groupOf = (p: ApiTokenPermission): Group => {
  const def = TOKEN_PERMISSIONS.find((d) => d.value === p);
  return p === "tools" || def?.scope === "read"
    ? "read"
    : def?.explicit
      ? "keys"
      : (def?.scope as "write" | "admin");
};
const groups = computed(() =>
  (["read", "write", "keys", "admin"] as const)
    .map((id) => ({
      id,
      items: request.scopes.filter((p) => groupOf(p) === id)
    }))
    .filter((g) => g.items.length > 0)
);
const selected = ref<ApiTokenPermission[]>(
  request.scopes.filter((p) => groupOf(p) === "read")
);
const count = (items: ApiTokenPermission[]) =>
  items.filter((p) => selected.value.includes(p)).length;
const toggle = (items: ApiTokenPermission[], on: boolean) => {
  const rest = selected.value.filter((p) => !items.includes(p));
  selected.value = on ? [...rest, ...items] : rest;
};
</script>

<template>
  <form
    class="flex flex-col gap-5"
    @submit.prevent="emits('answer', true, selected)">
    <!-- Who -->
    <header class="flex gap-3.5 items-start reveal">
      <span class="app-icon" :data-official="request.official || undefined">
        <i
          class="pi"
          :class="request.official ? 'pi-desktop' : 'pi-sparkles'"
          aria-hidden="true"></i>
      </span>
      <div class="flex flex-col gap-1.5 items-start min-w-0">
        <h1 class="break-words font-semibold max-w-full text-ink text-lg/6">
          {{ t("oauth.wants", { name: request.clientName }) }}
        </h1>
        <StatusPill
          v-if="request.official"
          dot
          tone="success"
          :label="t('oauth.official')" />
        <StatusPill v-else dot tone="warn" :label="t('oauth.unverified')" />
      </div>
    </header>

    <dl class="facts reveal well" style="--i: 1">
      <div>
        <dt>{{ t("oauth.account") }}</dt>
        <dd>{{ username }}</dd>
      </div>
      <div v-if="request.clientHost">
        <dt>{{ t("oauth.source") }}</dt>
        <dd>{{ request.clientHost }}</dd>
      </div>
      <div v-if="request.redirectHost">
        <dt>{{ t("oauth.sendsTo") }}</dt>
        <dd class="font-code text-xs/5">{{ request.redirectHost }}</dd>
      </div>
      <div>
        <dt>{{ t("oauth.requested") }}</dt>
        <dd>
          {{ fmtDateTime(request.createdAt) }}
          <span
            v-if="request.requestIp"
            class="font-code text-ink-muted text-xs"
            >({{ request.requestIp }})</span
          >
        </dd>
      </div>
    </dl>

    <!-- What to look out for -->
    <p
      v-if="request.device || request.local"
      class="caution reveal"
      style="--i: 2"
      role="note">
      <i class="mt-0.5 pi pi-exclamation-triangle" aria-hidden="true"></i>
      {{ request.device ? t("oauth.deviceWarning") : t("oauth.localWarning") }}
    </p>

    <!-- Permissions -->
    <fieldset class="flex flex-col gap-3 reveal" style="--i: 3">
      <legend class="font-medium mb-2 text-ink text-sm">
        {{ t("oauth.permissions") }}
      </legend>
      <div v-for="g in groups" :key="g.id" class="group" :data-kind="g.id">
        <label class="group-head" :for="`${uid}-${g.id}`">
          <Checkbox
            binary
            :indeterminate="
              count(g.items) > 0 && count(g.items) < g.items.length
            "
            :input-id="`${uid}-${g.id}`"
            :model-value="count(g.items) === g.items.length"
            @update:model-value="
              toggle(g.items, count(g.items) < g.items.length)
            " />
          <span class="flex flex-col min-w-0">
            <span class="font-medium text-ink text-sm">{{
              t(`oauth.groups.${g.id}`)
            }}</span>
            <span class="text-ink-muted text-xs">{{
              t(`oauth.groupDesc.${g.id}`)
            }}</span>
          </span>
        </label>
        <ul class="flex flex-col gap-1.5 pl-8">
          <li v-for="p in g.items" :key="p">
            <label
              class="cursor-pointer flex gap-2.5 items-center py-0.5 text-ink text-sm"
              :for="`${uid}-${p}`">
              <Checkbox
                v-model="selected"
                size="small"
                :input-id="`${uid}-${p}`"
                :value="p" />
              {{ t(`tokens.perm.${permissionKey(p)}`) }}
            </label>
          </li>
        </ul>
      </div>
    </fieldset>

    <Collapse class="-mt-3" :open="selected.length === 0">
      <p class="pt-3 text-warn text-xs" role="status">
        {{ t("oauth.pickOne") }}
      </p>
    </Collapse>
    <div class="flex flex-wrap gap-2 justify-end">
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy !== null"
        :label="t('oauth.deny')"
        :loading="busy === 'deny'"
        @click="emits('answer', false, [])"></Button>
      <SwapButton
        type="submit"
        :disabled="selected.length === 0 || busy !== null"
        :label="t('oauth.approve', { n: selected.length })"
        :loading="busy === 'approve'" />
    </div>
    <p class="text-ink-faint text-xs">{{ t("oauth.revokeNote") }}</p>
  </form>
</template>

<style scoped>
.app-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 2.75rem;
  height: 2.75rem;
  border-radius: 1rem;
  color: var(--warn);
  background: color-mix(in oklab, var(--warn) 14%, transparent);
}
.app-icon[data-official] {
  color: var(--accent);
  background: var(--accent-soft);
}
.facts {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  margin: 0;
  padding: 0.75rem 1rem;
  font-size: 0.875rem;
}
.facts > div {
  display: grid;
  grid-template-columns: 6.5rem minmax(0, 1fr);
  gap: 0.75rem;
}
.facts dt {
  color: var(--ink-muted);
}
.facts dd {
  margin: 0;
  color: var(--ink);
  overflow-wrap: anywhere;
}
.caution {
  display: flex;
  gap: 0.625rem;
  padding: 0.75rem 1rem;
  border-radius: 1rem;
  font-size: 0.8125rem;
  color: var(--warn);
  background: color-mix(in oklab, var(--warn) 10%, transparent);
}
.group {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}
/* The theme's radius makes small boxes look like radio buttons */
.group :deep(.p-checkbox-sm .p-checkbox-box) {
  border-radius: 0.3rem;
}
.group-head {
  display: flex;
  gap: 0.75rem;
  align-items: flex-start;
  cursor: pointer;
}
</style>
