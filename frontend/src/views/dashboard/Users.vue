<script setup lang="ts">
import type { UserProfileDTO } from "@api/types";
import type { DataTableCellEditCompleteEvent } from "primevue/datatable";
import { getAllUsrInfo } from "@api/admin/user";
import { deleteMultiUsrs, updateUsrInfo } from "@api/superadmin/user";
import { useConfirm } from "primevue/useconfirm";

/* Services */
const confirm = useConfirm();
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();

/* Stores */
const { isSuperadmin } = useUserStore();

/* Reactive */
const refUsrTable = useTemplateRef("user-table");
const usrTbl = reactive({
  selection: [] as UserProfileDTO[],
  loading: false
});
const busy = reactive({
  delSelUsrs: false,
  email: null as string | null
});
const dialog = reactive({
  target: null as UserProfileDTO | null,
  createUsr: false,
  createNewUsrs: false,
  updRols: false,
  mngSess: false,
  updPasswd: false
});

/* Actions */
const onEdit = async ({
  data,
  field,
  newValue,
  value
}: DataTableCellEditCompleteEvent) => {
  newValue = newValue.trim();
  value = value.trim();

  if (newValue === value) {
    return;
  }

  if (field === "displayName") {
    if (newValue.length === 0) {
      warn(t("users.nameEmpty"));
      return;
    }

    const msg = info(t("users.nameProgress"));
    try {
      await updateUsrInfo({
        username: data.username,
        displayName: newValue
      });
      success(t("users.nameDone"));
      refUsrTable.value?.refresh();
    } catch (err: unknown) {
      error((err as Error).message, t("users.nameFailed"));
    }
    remove(msg);
  }

  if (field === "email") {
    if (newValue.length === 0) {
      warn(t("users.emailEmpty"));
      return;
    }

    const msg = info(t("users.emailProgress"));
    try {
      await updateUsrInfo({
        username: data.username,
        email: newValue
      });
      success(t("users.emailDone"));
      refUsrTable.value?.refresh();
    } catch (err: unknown) {
      error((err as Error).message, t("users.emailFailed"));
    }
    remove(msg);
  }
};

/** An address the user changed links no external account until it is confirmed here */
const tryConfirmEmail = (data: UserProfileDTO) =>
  confirm.require({
    header: t("users.confirmEmail.title"),
    message: t("users.confirmEmail.message", {
      email: data.email,
      name: data.username
    }),
    icon: "pi pi-envelope",
    modal: true,
    acceptProps: { label: t("users.confirmEmail.title") },
    rejectProps: { severity: "secondary", variant: "outlined" },
    accept: async () => {
      const msg = info(t("users.emailProgress"));
      busy.email = data.username;
      try {
        await updateUsrInfo({ username: data.username, email: data.email });
        success(t("users.confirmEmail.done"));
        refUsrTable.value?.refresh();
      } catch (err: unknown) {
        error((err as Error).message, t("users.emailFailed"));
      }
      busy.email = null;
      remove(msg);
    }
  });

const tryDelSelUsrs = () =>
  confirm.require({
    header: t("users.del.header"),
    message: t("users.del.message", { n: usrTbl.selection.length }),
    icon: "pi pi-trash",
    modal: true,
    acceptProps: { severity: "danger", label: t("common.delete") },
    rejectProps: { severity: "secondary", variant: "outlined" },
    accept: async () => {
      busy.delSelUsrs = true;
      const msg = info(t("users.del.progress"));

      try {
        await deleteMultiUsrs({
          usernames: usrTbl.selection.map(({ username }) => username)
        });

        success(t("users.del.done"));
        usrTbl.selection = [];
        refUsrTable.value?.refresh();
      } catch (err: unknown) {
        error((err as Error).message, t("users.del.failed"));
      }

      remove(msg);
      busy.delSelUsrs = false;
    }
  });

/* Hooks */
onMounted(() => refUsrTable.value?.refresh());
</script>

<template>
  <section v-auto-height class="glass overflow-hidden rise">
    <UsrTbl
      v-model:selection="usrTbl.selection"
      v-model:loading="usrTbl.loading"
      ref="user-table"
      :editable="isSuperadmin"
      :refresh-fn="(params) => getAllUsrInfo({ ...params })"
      @cell-edit-complete="onEdit"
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
          :loading="usrTbl.loading"
          @click="refUsrTable?.refresh()"></Button>
        <template v-if="isSuperadmin">
          <Button
            icon="pi pi-id-card"
            severity="secondary"
            size="small"
            variant="outlined"
            :disabled="usrTbl.selection.length === 0"
            :label="t('users.updateRoles')"
            @click="dialog.updRols = true"></Button>
          <Button
            icon="pi pi-trash"
            severity="danger"
            size="small"
            variant="text"
            :disabled="usrTbl.selection.length === 0"
            :label="t('users.deleteSelected')"
            :loading="busy.delSelUsrs"
            @click="tryDelSelUsrs()"></Button>
          <Button
            icon="pi pi-file-import"
            severity="secondary"
            size="small"
            variant="outlined"
            :disabled="usrTbl.loading"
            :label="t('users.import')"
            @click="dialog.createNewUsrs = true"></Button>
          <Button
            icon="pi pi-user-plus"
            size="small"
            :disabled="usrTbl.loading"
            :label="t('users.create')"
            @click="dialog.createUsr = true"></Button>
        </template>
      </template>
      <template #operations>
        <Column v-if="isSuperadmin" :pt="{ bodyCell: { class: 'w-0' } }">
          <template #body="{ data }">
            <div class="flex flex-col justify-end sm:flex-row">
              <OperationButton
                v-if="data.emailConfirmed === false"
                icon="pi-envelope"
                severity="warn"
                :label="t('users.confirmEmail.title')"
                :loading="busy.email === data.username"
                @click="tryConfirmEmail(data)" />
              <OperationButton
                icon="pi-desktop"
                :label="t('users.manageSessions')"
                @click="
                  () => {
                    dialog.target = data;
                    dialog.mngSess = true;
                  }
                " />
              <OperationButton
                icon="pi-key"
                :label="t('users.resetPassword')"
                @click="
                  () => {
                    dialog.target = data;
                    dialog.updPasswd = true;
                  }
                " />
            </div>
          </template>
        </Column>
      </template>
    </UsrTbl>
  </section>

  <!-- Dialogs -->
  <CreateUsrDlg
    v-model:visible="dialog.createUsr"
    @success="refUsrTable?.refresh()" />
  <CreateNewUsrsDlg
    v-model:visible="dialog.createNewUsrs"
    @success="refUsrTable?.refresh()" />
  <UpdUsrRolesDlg
    v-model:visible="dialog.updRols"
    :users="usrTbl.selection"
    @success="refUsrTable?.refresh()" />
  <MngUsrSessDlg v-model:visible="dialog.mngSess" :user="dialog.target" />
  <UpdUsrPasswdDlg v-model:visible="dialog.updPasswd" :user="dialog.target" />
</template>
