<script setup lang="ts">
import { login } from "@api/authentication";
import { oidcLogin } from "@api/authentication/oauth";
import { signInSchema } from "@utils/schema";

/* Services */
const router = useRouter();
const { t, locale } = useI18n();
const { isDark, setPreference } = useTheme();
const { success, info, warn, error, remove } = useNotify();
const { isInvalid, clearInvalid, validate } = useFormValidator(signInSchema);

/* Stores */
const { oidcProviders } = useCommonStore();
const user = useUserStore();

/* Reactive */
const busy = ref(false);

/* Hooks */
onMounted(() => {
  // Result of an OIDC login redirect
  const query = router.currentRoute.value.query;
  if (query.oauth === "error") {
    error(
      String(query.message ?? t("auth.unknownError")),
      t("auth.signInFailed")
    );
    router.replace("/");
  }
});

/* Actions */
const trySignIn = async (ev: Event) => {
  // Validate form
  const result = validate(ev.target as HTMLFormElement);
  if (!result.success) {
    warn(result.issues![0].message, t("common.validationError"));
    return;
  }

  // Try to sign in
  busy.value = true;
  const msg = info(t("auth.signingIn"));

  try {
    const profile = await login({
      username: result.output.username,
      password: result.output.password,
      abort: { timeout: 20000 }
    });

    user.update(profile);
    router.push("/dashboard");
    success(t("auth.signedIn"));
  } catch (err: unknown) {
    error((err as Error).message, t("auth.signInFailed"));
  }

  remove(msg);
  busy.value = false;
};
</script>

<template>
  <main class="flex flex-col items-center justify-center min-h-dvh p-4">
    <!-- Corner controls -->
    <div class="fixed flex gap-1 right-4 top-4">
      <Button
        severity="secondary"
        variant="text"
        rounded
        :aria-label="isDark ? t('header.themeLight') : t('header.themeDark')"
        :icon="isDark ? 'pi pi-sun' : 'pi pi-moon'"
        @click="
          (ev: MouseEvent) =>
            setPreference(isDark ? 'light' : 'dark', ev.currentTarget)
        "></Button>
      <Button
        class="font-semibold text-sm w-10"
        severity="secondary"
        variant="text"
        rounded
        :aria-label="t('header.switchLang')"
        :label="t('header.langShort')"
        @click="locale = locale === 'zh-CN' ? 'en' : 'zh-CN'"></Button>
    </div>

    <div class="glass flex flex-col gap-6 max-w-sm p-7 rise w-full sm:p-8">
      <div class="flex flex-col gap-3 items-start">
        <img class="h-11 w-11" alt="" draggable="false" src="/favicon.svg" />
        <div>
          <h1 class="font-semibold text-2xl text-ink tracking-tight">
            {{ t("auth.title") }}
          </h1>
          <p class="text-ink-muted text-sm">{{ t("auth.subtitle") }}</p>
        </div>
      </div>

      <form class="flex flex-col gap-4" @submit.prevent="trySignIn">
        <Field :label="t('auth.username')" for="username">
          <InputText
            id="username"
            autocomplete="username"
            name="username"
            :disabled="busy"
            :invalid="isInvalid('username')"
            @focus="clearInvalid('username')" />
        </Field>
        <Field :label="t('auth.password')" for="password">
          <Password
            input-id="password"
            input-class="w-full"
            name="password"
            :disabled="busy"
            :feedback="false"
            :input-props="{ autocomplete: 'current-password' }"
            :invalid="isInvalid('password')"
            @focus="clearInvalid('password')"
            toggle-mask />
        </Field>
        <Button
          class="mt-1"
          type="submit"
          :label="t('auth.signIn')"
          :loading="busy"></Button>
      </form>

      <!-- OIDC list -->
      <template v-if="(oidcProviders?.length ?? 0) > 0">
        <div class="flex gap-3 items-center text-ink-faint text-xs">
          <span class="bg-hairline grow h-px"></span>
          {{ t("auth.or") }}
          <span class="bg-hairline grow h-px"></span>
        </div>
        <div class="flex flex-col gap-2">
          <Button
            v-for="item in oidcProviders"
            :key="item.provider"
            class="gap-2.5"
            severity="secondary"
            variant="outlined"
            :disabled="busy"
            @click="oidcLogin(item.provider)">
            <img class="h-5" alt="" :src="item.logo" />
            <span>{{
              t("auth.continueWith", { name: item.displayName })
            }}</span>
          </Button>
        </div>
      </template>
    </div>
  </main>
</template>
