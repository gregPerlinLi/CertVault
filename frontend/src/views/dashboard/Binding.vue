<script setup lang="ts">
import type { CaInfoDTO, UserProfileDTO } from "@api/types";
import { getAllCaBindedUsrs, unbindCaFromUsrs } from "@api/admin/cert/binding";
import { useConfirm } from "primevue/useconfirm";

/* Services */
const confirm = useConfirm();
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

/* Reactives */
const refUsrTable = useTemplateRef("usr-table");
const busyUnbind = ref(false);
const caSelection = ref<CaInfoDTO | null>(null);

const usrTable = reactive({
  search: "",
  selection: [] as UserProfileDTO[],
  loading: false
});
const dialog = reactive({
  bind: false,
  info: false
});

/* Actions */
const tryUnbind = () =>
  confirm.require({
    header: t("binding.unbindHeader"),
    message: t("binding.unbindMessage", { n: usrTable.selection.length }),
    icon: "pi pi-link",
    modal: true,
    acceptProps: { severity: "danger", label: t("binding.unbind") },
    rejectProps: { severity: "secondary", variant: "outlined" },
    accept: async () => {
      busyUnbind.value = true;
      const msg = info(t("binding.unbindProgress"));

      try {
        await unbindCaFromUsrs({
          caUuid: caSelection.value!.uuid,
          usernames: usrTable.selection.map(({ username }) => username)
        });

        usrTable.selection = [];
        refUsrTable.value?.refresh();
        success(t("binding.unbindDone"));
      } catch (err: unknown) {
        error((err as Error).message, t("binding.unbindFailed"));
      }

      remove(msg);
      busyUnbind.value = false;
    }
  });

/* Watches */
watch(caSelection, async () => {
  usrTable.search = "";
  await nextTick();
  refUsrTable.value?.refresh();
});
</script>

<template>
  <div class="flex flex-col gap-4">
    <!-- CA picker -->
    <section
      class="flex flex-col gap-4 glass p-5 rise lg:flex-row lg:items-end">
      <Field
        class="grow"
        :hint="t('binding.pickHint')"
        :label="t('binding.caLabel')">
        <SelectCa
          v-model:selection="caSelection"
          option-label="comment"
          variant="binding"
          :visible="true" />
      </Field>
      <Button
        class="self-start lg:mb-6 lg:self-end"
        icon="pi pi-info-circle"
        severity="secondary"
        variant="outlined"
        :disabled="caSelection === null"
        :label="t('binding.caInfo')"
        @click="dialog.info = true"></Button>
    </section>

    <!-- Bound users -->
    <Transition name="fade" mode="out-in">
      <section
        v-if="caSelection === null"
        class="flex flex-col gap-3 glass items-center px-6 py-20 text-center">
        <span
          class="bg-accent-soft grid h-12 place-items-center rounded-2xl text-accent w-12">
          <i class="pi pi-link text-lg"></i>
        </span>
        <p class="font-semibold text-ink">{{ t("binding.pick") }}</p>
      </section>
      <section v-else v-auto-height class="glass overflow-hidden">
        <UsrTbl
          v-model:search="usrTable.search"
          v-model:selection="usrTable.selection"
          v-model:loading="usrTable.loading"
          ref="usr-table"
          :refresh-fn="
            (page, limit, keyword, abort) =>
              getAllCaBindedUsrs({
                uuid: caSelection!.uuid,
                page,
                limit,
                keyword,
                orderBy: 'role',
                isAsc: false,
                abort
              })
          "
          selectable>
          <template #actions>
            <Button
              v-tooltip.bottom="t('common.refresh')"
              icon="pi pi-refresh"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="t('common.refresh')"
              :loading="usrTable.loading"
              @click="refUsrTable?.refresh()"></Button>
            <Button
              icon="pi pi-times"
              severity="danger"
              size="small"
              variant="text"
              :disabled="usrTable.loading || usrTable.selection.length === 0"
              :label="t('binding.unbind')"
              :loading="busyUnbind"
              @click="tryUnbind"></Button>
            <Button
              icon="pi pi-link"
              size="small"
              :disabled="usrTable.loading"
              :label="t('binding.bind')"
              @click="dialog.bind = true"></Button>
          </template>
        </UsrTbl>
      </section>
    </Transition>
  </div>

  <!-- Dialogs -->
  <BindUsrsDlg
    v-model:visible="dialog.bind"
    :ca="caSelection"
    @success="refUsrTable?.refresh()" />
  <DispCertInfoDlg
    v-model:visible="dialog.info"
    variant="ca"
    :data="caSelection ?? undefined" />
</template>
