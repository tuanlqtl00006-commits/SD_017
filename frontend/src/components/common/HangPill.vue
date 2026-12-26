<script setup>
// Nhãn hạng thành viên, dùng chung ở danh sách khách, bán quầy, cài đặt.
import { computed } from 'vue'
import { LOP_HANG } from '../../services/hangThanhVienService'

const props = defineProps({ ma: { type: String, required: true }, ten: { type: String, required: true } })
const lop = computed(() => LOP_HANG[props.ma] ?? 'ad-pill-gray')
</script>

<template>
  <span class="ad-pill" :class="lop" data-testid="hang-pill"><i class="bi bi-award" aria-hidden="true"></i>{{ ten }}</span>
</template>
