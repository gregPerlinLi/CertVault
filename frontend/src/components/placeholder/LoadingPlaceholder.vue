<template>
  <div class="flex flex-col gap-3 p-5">
    <Skeleton v-for="i in 5" :key="i" height="2.25rem" border-radius="12px" />
  </div>
</template>
