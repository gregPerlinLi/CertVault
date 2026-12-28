<script setup lang="ts">
/* Services */
const { t } = useI18n();
</script>

<template>
  <div class="flex flex-col gap-4">
    <Island
      class="rise"
      :description="t('audit.desc')"
      :padded="false"
      :title="t('audit.title')">
      <AuditLogTbl scope="all" />
    </Island>
  </div>
</template>
