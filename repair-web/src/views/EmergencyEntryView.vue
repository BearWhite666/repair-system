<script setup lang="ts">
import { simulation } from '@/api/emergencies'
import EmergencyView from '@/views/EmergencyView.vue'
import ProductionEmergencyView from '@/views/ProductionEmergencyView.vue'
</script>
<template>
  <EmergencyView v-if="simulation" />
  <ProductionEmergencyView v-else />
</template>
