<script setup>
import { computed } from 'vue'
import { groupChannelsByPlatform } from '../collectionChannels.js'

const props = defineProps({ channels: { type: Array, required: true } })
const platforms = computed(() => groupChannelsByPlatform(props.channels))
</script>

<template>
  <div class="platform-channel-grid">
    <section v-for="platform in platforms" :key="platform.code" class="platform-channel-card" :aria-label="platform.name">
      <h3>{{ platform.name }}</h3>
      <slot :channels="platform.channels" />
    </section>
  </div>
</template>

<style scoped>
.platform-channel-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 200px), 1fr));
  gap: 12px;
  margin-block: 10px 4px;
}

.platform-channel-card {
  min-width: 0;
  padding: 10px 12px;
  border: 1px solid #dbe4f1;
  border-radius: 9px;
  background: #fff;
}

.platform-channel-card h3 {
  margin: 0 0 5px;
  padding-bottom: 8px;
  border-bottom: 1px solid #edf1f7;
  color: #172238;
  font-size: 14px;
}
</style>
