<script setup>
// Vận đơn Giao Hàng Nhanh của một đơn: mã, trạng thái, hành trình, link tra cứu (màn admin và màn đơn của khách dùng chung).
import { useToast } from '../../composables/useToast'
import { formatNgayGio } from '../../utils/format'

const props = defineProps({ vanDon: { type: Object, required: true }, choKhach: { type: Boolean, default: false } })
const toast = useToast()
async function chep() {
  try {
    await navigator.clipboard.writeText(props.vanDon.ma)
    toast.success('Đã chép mã vận đơn.')
  } catch {
    toast.error('Trình duyệt không cho chép, bạn bôi đen mã để chép.')
  }
}
</script>

<template>
  <section class="ad-card" aria-labelledby="vd-title" data-testid="van-don">
    <div class="ad-card-head flex-wrap gap-2">
      <span class="ad-icon-box"><i class="bi bi-truck" aria-hidden="true"></i></span>
      <h2 id="vd-title" class="ad-card-title mb-0">Vận đơn Giao Hàng Nhanh</h2>
      <span class="ad-pill" :class="vanDon.canXuLy ? 'ad-pill-amber' : vanDon.trangThai === 'delivered' ? 'ad-pill-green' : 'ad-pill-blue'" data-testid="vd-trang-thai">{{ vanDon.ten }}</span>
    </div>
    <p class="mt-3 mb-2">
      Mã vận đơn <strong class="font-monospace" data-testid="vd-ma">{{ vanDon.ma }}</strong>
      <button type="button" class="btn btn-link btn-sm py-0" @click="chep">Chép mã</button>
      <a v-if="vanDon.link" :href="vanDon.link" target="_blank" rel="noopener noreferrer" class="small">Tra cứu trên trang GHN</a>
    </p>
    <p v-if="vanDon.canXuLy && !choKhach" class="small text-danger mb-2" data-testid="vd-can-xu-ly">
      {{ vanDon.trangThai === 'cancel' ? 'Vận đơn đã hủy bên GHN. Đơn còn Chờ giao hàng thì gửi lại được.' : 'Cần xem lại: gọi cho khách hoặc liên hệ GHN.' }}
    </p>
    <ol class="vd-ds">
      <li v-for="(b, i) in [...vanDon.hanhTrinh].reverse()" :key="i" :class="{ on: i === 0 }">
        <span>{{ b.ten }}</span> <small class="text-muted">{{ formatNgayGio(b.thoiGian) }}</small>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.vd-ds {
  margin: 0;
  padding: 0 0 0 18px;
  list-style: none;
  border-left: 2px solid #e2e8f0;
}
.vd-ds li {
  position: relative;
  padding: 3px 0;
  color: #64748b;
}
.vd-ds li::before {
  position: absolute;
  top: 11px;
  left: -24px;
  width: 10px;
  height: 10px;
  content: '';
  background: #cbd5e1;
  border-radius: 50%;
}
.vd-ds li.on {
  font-weight: 600;
  color: #0f172a;
}
.vd-ds li.on::before {
  background: #0977ec;
}
</style>
