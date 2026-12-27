<script setup lang="ts">
// The logo of this installation, or another image in its place. Falls back to the built-in one
import { DEFAULT_LOGO } from "@/composables/branding";

// Properties
const { src } = defineProps<{ src?: string }>();

/* Services */
const { logo } = useBranding();

/* Reactive */
const failed = ref(false);

/* Computed */
const wanted = computed(() => src ?? logo.value);
watch(wanted, () => (failed.value = false));
</script>

<template>
  <img
    class="object-contain"
    alt=""
    draggable="false"
    :src="failed ? DEFAULT_LOGO : wanted || DEFAULT_LOGO"
    @error="failed = true" />
</template>
