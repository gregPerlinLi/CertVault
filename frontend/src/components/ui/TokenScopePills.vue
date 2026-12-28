<script setup lang="ts">
// Scopes of an API token, each with the permissions it is narrowed to
import type { ApiTokenPermission, ApiTokenScope } from "@api/types";
import { permissionKey, scopeCoverage } from "@utils/token-permissions";

const { scopes, permissions = [] } = defineProps<{
  scopes: ApiTokenScope[];
  permissions?: ApiTokenPermission[];
}>();

/* Services */
const { t } = useI18n();

/* Computed */
const items = computed(() =>
  scopes.map((scope) => {
    const c = scopeCoverage(scope, permissions);
    const names = [...c.granted, ...c.explicit].map((p) =>
      t(`tokens.perm.${permissionKey(p)}`)
    );
    return {
      scope,
      narrowed: !c.all,
      count: c.granted.length,
      keys: c.explicit.length > 0,
      title: c.all
        ? t("tokens.scopeAll") +
          (names.length > 0 ? ` + ${names.join(t("tokens.listSep"))}` : "")
        : names.join(t("tokens.listSep"))
    };
  })
);

/* Helpers */
const tone = (s: ApiTokenScope) =>
  s === "admin" ? "danger" : s === "write" ? "warn" : "accent";
</script>

<template>
  <div class="flex flex-wrap gap-1">
    <StatusPill
      v-for="i in items"
      :key="i.scope"
      v-tooltip.top="i.title"
      :aria-label="`${i.scope}: ${i.title}`"
      :label="
        (i.narrowed ? `${i.scope} · ${i.count}` : i.scope) +
        (i.keys ? ` + ${t('tokens.keysShort')}` : '')
      "
      :tone="tone(i.scope)" />
  </div>
</template>
