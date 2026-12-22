<script setup lang="ts">
import { setAccessToken } from "@api/auth-token";
import { forceLogoutUsr, getUsrLoginRecs } from "@api/user/user";

/* Services */
const router = useRouter();
const { t } = useI18n();

/* Stores */
const user = useUserStore();

/* Reactives */
const refOnlineSessTbl = useTemplateRef("online-sess-tbl");
const refOfflineSessTbl = useTemplateRef("offline-sess-tbl");
const refApiTokenTbl = useTemplateRef("api-token-tbl");

/* Hooks */
onMounted(() => {
  refOnlineSessTbl.value?.refresh();
  refOfflineSessTbl.value?.refresh();
  refApiTokenTbl.value?.refresh();
});
</script>

<template>
  <div class="flex flex-col gap-4">
    <Island
      class="rise"
      :description="t('security.onlineDesc')"
      :padded="false"
      :title="t('security.onlineTitle')">
      <OnlineSessTbl
        ref="online-sess-tbl"
        :fetch-fn="
          (abort) =>
            getUsrLoginRecs({
              page: 1,
              limit: 5,
              status: 1,
              orderBy: 'loginTime',
              isAsc: false,
              abort
            })
        "
        :sign-out-all-fn="
          async () => {
            await forceLogoutUsr();
            setAccessToken(null);
            user.clear();
            router.push('/');
          }
        " />
    </Island>

    <Island
      class="rise"
      style="--i: 1"
      :padded="false"
      :title="t('security.tokensTitle')">
      <template #description>
        {{ t("security.tokensDesc") }}
        <code class="font-code text-ink text-xs"
          >Authorization: Bearer &lt;token&gt;</code
        >
      </template>
      <ApiTokenTbl ref="api-token-tbl" />
    </Island>

    <Island
      class="rise"
      style="--i: 2"
      :description="t('mcp.desc')"
      :title="t('mcp.title')">
      <McpConnectPanel @created="refApiTokenTbl?.refresh()" />
    </Island>

    <Island
      class="rise"
      style="--i: 3"
      :description="t('security.offlineDesc')"
      :padded="false"
      :title="t('security.offlineTitle')">
      <OfflineSessTbl
        ref="offline-sess-tbl"
        :fetch-fn="
          (abort) =>
            getUsrLoginRecs({
              page: 1,
              limit: 20,
              status: 0,
              orderBy: 'loginTime',
              isAsc: false,
              abort
            })
        " />
    </Island>

    <Island
      class="rise"
      style="--i: 4"
      :description="t('security.activityDesc')"
      :padded="false"
      :title="t('security.activityTitle')">
      <AuditLogTbl scope="own" />
    </Island>
  </div>
</template>
