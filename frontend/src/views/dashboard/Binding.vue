<script setup lang="ts">
// Who may issue from which CA: the CAs on one side, the users of the chosen one on the other. Below lg only one
// side shows at a time. The chosen CA is in the address, so reloading and the back button keep it.
import type { CaInfoDTO } from "@api/types";
import { getAllCaInfo } from "@api/admin/cert/ca";

const PATH = "/dashboard/binding";

/* Services */
const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const { error } = useNotify();
const isWide = useMediaQuery("(min-width: 1024px)");

/* Reactive */
const ca = ref<CaInfoDTO | null>(null);
const cas = ref<CaInfoDTO[]>([]);
const info = ref(false);

/* Computed */
const chosen = computed(() =>
  typeof route.query.ca === "string" ? route.query.ca : undefined
);

/* Actions */
const pick = (c: CaInfoDTO) => {
  if (c.uuid === chosen.value) {
    return;
  }
  ca.value = c;
  const to = { path: PATH, query: { ca: c.uuid } };
  if (isWide.value) {
    router.replace(to);
  } else {
    router.push(to);
  }
};
const back = () => router.replace(PATH);
/** Beside the list there is always room for one */
const pickFirst = () => {
  if (isWide.value && !chosen.value && cas.value[0]) {
    pick(cas.value[0]);
  }
};
const onLoaded = (list: CaInfoDTO[]) => {
  cas.value = list;
  pickFirst();
};

/* Watches */
watch(isWide, pickFirst);
watch(
  chosen,
  async (uuid) => {
    if (route.path !== PATH || uuid === ca.value?.uuid) {
      return;
    }
    ca.value = cas.value.find((c) => c.uuid === uuid) ?? null;
    if (!uuid || ca.value) {
      return;
    }
    try {
      const page = await getAllCaInfo({ page: 1, limit: 1, keyword: uuid });
      if (chosen.value !== uuid) {
        return;
      }
      ca.value = page.list?.find((c) => c.uuid === uuid) ?? null;
      if (!ca.value) {
        await back();
        pickFirst();
      }
    } catch (err: unknown) {
      error((err as Error).message, t("selectCa.failed"));
    }
  },
  { immediate: true }
);
</script>

<template>
  <div
    class="gap-4 grid grid-cols-[minmax(0,1fr)] items-start lg:grid-cols-[minmax(16rem,20rem)_minmax(0,1fr)]">
    <BindingCaList
      v-show="isWide || !chosen"
      class="rise"
      :selected="chosen"
      @loaded="onLoaded"
      @pick="pick" />
    <Transition mode="out-in" name="fade">
      <BindingUsers
        v-if="ca && chosen"
        :key="ca.uuid"
        :ca="ca"
        @back="back"
        @info="info = true" />
      <section
        v-else-if="isWide && !chosen"
        class="flex flex-col gap-3 glass items-center px-6 py-20 text-center">
        <span
          class="bg-accent-soft grid h-12 place-items-center rounded-2xl text-accent w-12">
          <i class="pi pi-link text-lg" aria-hidden="true"></i>
        </span>
        <p class="text-ink-muted text-sm">{{ t("binding.pick") }}</p>
      </section>
    </Transition>
  </div>

  <DispCertInfoDlg
    v-model:visible="info"
    variant="ca"
    :data="ca ?? undefined" />
</template>
