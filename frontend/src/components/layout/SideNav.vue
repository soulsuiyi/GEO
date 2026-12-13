<script setup>
import { Aim, TrendCharts, Collection, ChatLineSquare, PriceTag, Key, User, OfficeBuilding, SetUp } from '@element-plus/icons-vue'
import WordMark from './WordMark.vue'

defineProps({ navigation: Array, page: String, busy: Boolean })
defineEmits(['choose'])
const icons = { Aim, TrendCharts, Collection, ChatLineSquare, PriceTag, Key, User, OfficeBuilding, SetUp }
</script>

<template>
  <nav aria-label="工作台导航" class="sidebar">
    <WordMark />
    <template v-for="(item, index) in navigation" :key="item.id">
      <small v-if="navigation[index - 1]?.group !== item.group">{{ item.group }}</small>
      <button :aria-current="page === item.id ? 'page' : null" :disabled="busy" @click="$emit('choose', item.id)">
        <component :is="icons[item.icon]" aria-hidden="true" />
        {{ item.name }}
      </button>
    </template>
  </nav>
</template>
