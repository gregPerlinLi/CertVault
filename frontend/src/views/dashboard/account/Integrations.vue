<script setup lang="ts">
/* Services */
const { t } = useI18n();

/* Reactives */
const refApiTokenTbl = useTemplateRef("api-token-tbl");
const refOAuthAppTbl = useTemplateRef("oauth-app-tbl");

/* Hooks */
onMounted(() => {
  refApiTokenTbl.value?.refresh();
  refOAuthAppTbl.value?.refresh();
});
</script>

<template>
  <div class="flex flex-col gap-4">
    <Island class="rise" :description="t('mcp.desc')" :title="t('mcp.title')">
      <McpConnectPanel @created="refApiTokenTbl?.refresh()" />
    </Island>

    <Island
      class="rise"
      style="--i: 1"
      :description="t('oauth.apps.desc')"
      :padded="false"
      :title="t('oauth.apps.title')">
      <OAuthAppTbl ref="oauth-app-tbl" scope="own" />
    </Island>

    <Island
      class="rise"
      style="--i: 2"
      :padded="false"
      :title="t('integrations.tokensTitle')">
      <template #description>
        {{ t("integrations.tokensDesc") }}
        <code class="font-code text-ink text-xs"
          >Authorization: Bearer &lt;token&gt;</code
        >
      </template>
      <ApiTokenTbl ref="api-token-tbl" />
    </Island>
  </div>
</template>
