<script setup>
// Hai nút nhỏ trên sản phẩm: yêu thích (trái tim) và chọn để so sánh. Dùng ở thẻ sản phẩm và trang chi tiết (coChu: có chữ kèm).
import { computed } from 'vue'
import { SO_SANH_TOI_DA, useSanPhamLuu } from '../../composables/useSanPhamLuu'
import { useToast } from '../../composables/useToast'

const props = defineProps({
  sp: { type: Object, required: true }, // { id, ten, anhChinh, minPrice, tongSoLuongTon }
  coChu: { type: Boolean, default: false },
})
const toast = useToast()
const { laYeuThich, doiYeuThich, dangSoSanh, doiSoSanh } = useSanPhamLuu()
const thich = computed(() => laYeuThich(props.sp.id))
const chon = computed(() => dangSoSanh(props.sp.id))

function bamSoSanh() {
  if (doiSoSanh(props.sp) === 'day') toast.error(`Chỉ so sánh được ${SO_SANH_TOI_DA} sản phẩm một lần. Bỏ bớt một sản phẩm rồi chọn lại.`)
}
</script>

<template>
  <span class="nls" :class="{ 'co-chu': coChu }" @click.stop @keydown.enter.stop>
    <button type="button" class="nls-nut is-tim" :class="{ on: thich }" :aria-pressed="thich" :aria-label="thich ? `Bỏ yêu thích ${sp.ten}` : `Yêu thích ${sp.ten}`" :title="thich ? 'Bỏ yêu thích' : 'Yêu thích'" data-testid="nut-yeu-thich" @click="doiYeuThich(sp.id, sp)">
      <i class="bi" :class="thich ? 'bi-heart-fill' : 'bi-heart'" aria-hidden="true"></i><span v-if="coChu">{{ thich ? 'Đã yêu thích' : 'Yêu thích' }}</span>
    </button>
    <button type="button" class="nls-nut" :class="{ on: chon }" :aria-pressed="chon" :aria-label="chon ? `Bỏ so sánh ${sp.ten}` : `So sánh ${sp.ten}`" :title="chon ? 'Bỏ so sánh' : 'Chọn để so sánh'" data-testid="nut-so-sanh" @click="bamSoSanh">
      <i class="bi" :class="chon ? 'bi-check2-square' : 'bi-layout-three-columns'" aria-hidden="true"></i><span v-if="coChu">{{ chon ? 'Đang so sánh' : 'So sánh' }}</span>
    </button>
  </span>
</template>

<style scoped>
.nls {
  display: inline-flex;
  flex-direction: column;
  gap: 6px;
}
.nls.co-chu {
  flex-flow: row wrap;
  gap: 8px;
}
.nls-nut {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 34px;
  height: 34px;
  padding: 0;
  font-size: 0.95rem;
  color: #475569;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 999px;
  transition: color 0.15s ease, border-color 0.15s ease;
}
.co-chu .nls-nut {
  width: auto;
  padding: 0 14px;
  font-size: 0.88rem;
  font-weight: 600;
}
.nls-nut:hover,
.nls-nut:focus-visible {
  color: #1d4ed8;
  border-color: #1d4ed8;
}
.nls-nut.on {
  color: #1d4ed8;
  background: #eff6ff;
  border-color: #bfdbfe;
}
.nls-nut.is-tim.on {
  color: #e11d48;
  background: #fff1f2;
  border-color: #fecdd3;
}
</style>
