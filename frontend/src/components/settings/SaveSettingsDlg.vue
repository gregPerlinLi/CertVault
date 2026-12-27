<script setup lang="ts">
// Review the changed settings and confirm who is asking
import type { IdentityProof, SystemSettingDTO } from "@api/types";
import { updateSystemSettings } from "@api/superadmin/settings";
import { settingText } from "@utils/settings";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { changes } = defineProps<{
  changes: { setting: SystemSettingDTO; value: string | null }[];
}>();

// Emits
const emits = defineEmits<{ saved: [] }>();

/* Services */
const { t } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const password = ref("");
const busy = ref(false);

/* Computed */
const movesPasskeys = computed(() =>
  changes.some(({ setting }) => setting.key === "auth.passkey.rp-id")
);

/* Actions */
const show = (s: SystemSettingDTO, value: string) =>
  s.type === "BOOLEAN"
    ? t(value === "true" ? "settings.on" : "settings.off")
    : value || t("settings.empty");
const save = async (proof: IdentityProof) => {
  busy.value = true;
  try {
    await updateSystemSettings({
      values: Object.fromEntries(
        changes.map(({ setting, value }) => [setting.key, value])
      ),
      ...proof
    });
    success(t("settings.saved"));
    emits("saved");
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("settings.saveFailed"), 8000);
  }
  password.value = "";
  busy.value = false;
};

/* Watches */
watch(visible, () => (password.value = ""));
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-sliders-h"
    width="34rem"
    :closable="!busy"
    :title="t('settings.review')">
    <form
      :id="`${uid}-form`"
      class="flex flex-col gap-4"
      @submit.prevent="save({ password })">
      <ul class="flex flex-col gap-2">
        <li
          v-for="{ setting, value } in changes"
          :key="setting.key"
          class="px-3.5 py-2.5 rounded-[14px] well">
          <p class="font-medium text-ink text-sm">
            {{ t(settingText(setting.key).label) }}
          </p>
          <p
            v-if="setting.type === 'IMAGE'"
            class="flex gap-2.5 items-center mt-1.5 text-ink-muted text-xs">
            <AppMark class="h-7 opacity-50 w-7" :src="setting.value" />
            <i
              class="pi pi-arrow-right text-[0.625rem]"
              :aria-label="t('settings.becomes')"
              role="img"></i>
            <AppMark class="h-7 w-7" :src="value ?? setting.defaultValue" />
            <template v-if="value === null">
              ({{ t("settings.fromEnv") }})
            </template>
          </p>
          <p v-else class="break-all text-ink-muted text-xs">
            <span class="line-through">{{ show(setting, setting.value) }}</span>
            <i
              class="mx-1.5 pi pi-arrow-right text-[0.625rem]"
              :aria-label="t('settings.becomes')"
              role="img"></i>
            <span class="text-ink">{{
              show(setting, value ?? setting.defaultValue)
            }}</span>
            <template v-if="value === null">
              ({{ t("settings.fromEnv") }})
            </template>
          </p>
        </li>
      </ul>
      <p v-if="movesPasskeys" class="text-danger text-sm" role="note">
        {{ t("settings.rpIdWarning") }}
      </p>
      <IdentityField
        v-model="password"
        :disabled="busy"
        :input-id="`${uid}-password`"
        @passkey="save" />
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        type="submit"
        :disabled="!password"
        :form="`${uid}-form`"
        :label="t('common.save')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
