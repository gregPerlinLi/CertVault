<script setup lang="ts">
import type { UserProfileDTO } from "@/api/types";
import { forceLogoutUsr, getUsrAllLoginRecs } from "@/api/superadmin/user";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
defineProps<{ user: UserProfileDTO | null }>();

/* Services */
const { t } = useI18n();
const { reset, cancel } = useAsyncGuard();

/* Reactive */
const refOnlineSessTbl = useTemplateRef("online-sess-tbl");
const refOfflineSessTbl = useTemplateRef("offline-sess-tbl");

/* Watches */
watch(visible, async (newValue) => {
  if (newValue) {
    reset();
    await nextTick();
    refOnlineSessTbl.value?.reset();
    refOfflineSessTbl.value?.reset();
    refOnlineSessTbl.value?.refresh();
    refOfflineSessTbl.value?.refresh();
  } else {
    cancel();
    refOnlineSessTbl.value?.cancel();
    refOfflineSessTbl.value?.cancel();

    refOnlineSessTbl.value?.resetStates();
    refOfflineSessTbl.value?.resetStates();
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-desktop"
    width="60rem"
    :subtitle="t('userSessions.subtitle', { name: user?.displayName ?? '' })"
    :title="t('userSessions.title')">
    <div class="flex flex-col gap-6">
      <section class="flex flex-col gap-3">
        <h3 class="font-semibold text-ink text-sm">
          {{ t("userSessions.online") }}
        </h3>
        <OnlineSessTbl
          ref="online-sess-tbl"
          :fetch-fn="
            (abort) =>
              getUsrAllLoginRecs({
                page: 1,
                limit: 5,
                status: 1,
                username: user!.username,
                orderBy: 'loginTime',
                isAsc: false,
                abort
              })
          "
          :sign-out-all-fn="
            async (abort) => {
              await forceLogoutUsr({ username: user!.username, abort });
            }
          " />
      </section>
      <section class="flex flex-col gap-3">
        <h3 class="font-semibold text-ink text-sm">
          {{ t("userSessions.offline") }}
        </h3>
        <OfflineSessTbl
          ref="offline-sess-tbl"
          :fetch-fn="
            (abort) =>
              getUsrAllLoginRecs({
                page: 1,
                limit: 20,
                status: 0,
                username: user!.username,
                orderBy: 'loginTime',
                isAsc: false,
                abort
              })
          " />
      </section>
    </div>
  </GlassDialog>
</template>
