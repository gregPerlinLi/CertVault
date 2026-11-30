<script setup lang="ts">
import { setAccessToken } from "@api/auth-token";
import { forceLogoutUsr, getUsrLoginRecs } from "@api/user/user";

/* Services */
const router = useRouter();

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
  <!-- Header -->
  <Breadcrumb
    :home="{ icon: 'pi pi-home' }"
    :model="[
      {
        label: 'My Account',
        icon: 'pi pi-user'
      },
      {
        label: 'Security',
        icon: 'pi pi-shield'
      }
    ]">
    <template #item="{ item }">
      <div class="flex gap-2 items-center">
        <span :class="item.icon"></span>
        <span>{{ item.label }}</span>
      </div>
    </template>
  </Breadcrumb>

  <!-- Main -->
  <h2 class="font-bold my-4 text-lg">Online Sessions</h2>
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

  <h2 class="font-bold mt-4 text-lg">API Tokens</h2>
  <p class="mb-4 text-neutral-500 text-sm">
    Personal access tokens for the CertVault CLI and automation. Send them as
    <code>Authorization: Bearer &lt;token&gt;</code>.
  </p>
  <ApiTokenTbl ref="api-token-tbl" />

  <h2 class="font-bold my-4 text-lg">Last 20 Offline Sessions</h2>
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
</template>
