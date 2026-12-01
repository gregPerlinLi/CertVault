<script setup lang="ts">
import type { CaInfoDTO, UserProfileDTO } from "@api/types";
import { bindCaToUsrs, getAllCaNotBindedUsrs } from "@api/admin/cert/binding";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const props = defineProps<{ ca: CaInfoDTO | null }>();

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

const refUsrTable = useTemplateRef("usr-table");

/* Reactives */
const busyBind = ref(false);

const usrTable = reactive({
  selection: [] as UserProfileDTO[],
  loading: false
});

/* Actions */
const tryBind = async () => {
  busyBind.value = true;
  const msg = info(t("binding.bindProgress"));

  try {
    await bindCaToUsrs({
      caUuid: props.ca!.uuid,
      usernames: usrTable.selection.map(({ username }) => username)
    });

    emits("success");
    visible.value = false;
    success(t("binding.bindDone"));
  } catch (err: unknown) {
    error((err as Error).message, t("binding.bindFailed"));
  }

  remove(msg);
  busyBind.value = false;
};

/* Watches */
watch(visible, async (newValue) => {
  if (newValue) {
    await nextTick();
    refUsrTable.value?.reset();
    refUsrTable.value?.refresh();
  } else {
    refUsrTable.value?.cancel();
    busyBind.value = false;
    refUsrTable.value?.resetStates();
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-link"
    width="56rem"
    :closable="!busyBind"
    :subtitle="t('binding.dlgSubtitle', { ca: ca?.comment ?? '' })"
    :title="t('binding.dlgTitle')">
    <UsrTbl
      v-model:selection="usrTable.selection"
      v-model:loading="usrTable.loading"
      ref="usr-table"
      :refresh-fn="
        (page, limit, keyword, abort) =>
          getAllCaNotBindedUsrs({
            uuid: ca!.uuid,
            page,
            limit,
            keyword,
            orderBy: 'role',
            isAsc: false,
            abort
          })
      "
      selectable />

    <template #footer>
      <Button
        class="mr-auto"
        icon="pi pi-refresh"
        severity="secondary"
        variant="text"
        :disabled="busyBind"
        :label="t('common.refresh')"
        :loading="usrTable.loading"
        @click="refUsrTable?.refresh()"></Button>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busyBind"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        icon="pi pi-link"
        :disabled="usrTable.selection.length === 0"
        :label="t('binding.submit', { n: usrTable.selection.length })"
        :loading="busyBind"
        @click="tryBind"></Button>
    </template>
  </GlassDialog>
</template>
