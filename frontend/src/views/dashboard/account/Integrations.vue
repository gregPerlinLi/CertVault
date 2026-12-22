<script setup lang="ts">
/* Services */
const { t } = useI18n();

/* Reactives */
const refApiTokenTbl = useTemplateRef("api-token-tbl");

/* Hooks */
onMounted(() => refApiTokenTbl.value?.refresh());
</script>

<template>
  <div class="flex flex-col gap-4">
    <Island class="rise" :padded="false" :title="t('integrations.tokensTitle')">
      <template #description>
        {{ t("integrations.tokensDesc") }}
        <code class="font-code text-ink text-xs"
          >Authorization: Bearer &lt;token&gt;</code
        >
      </template>
      <ApiTokenTbl ref="api-token-tbl" />
    </Island>

    <Island
      class="rise"
      style="--i: 1"
      :description="t('mcp.desc')"
      :title="t('mcp.title')">
      <McpConnectPanel @created="refApiTokenTbl?.refresh()" />
    </Island>
  </div>
</template>
