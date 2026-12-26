<script setup>
// Thẻ hạng thành viên ở trang tài khoản của khách: hạng, điểm, còn thiếu bao nhiêu để lên hạng, ưu đãi các hạng.
// Tải lỗi hoặc cửa hàng tắt hạng thì không hiện gì.
import { computed, onMounted, ref } from 'vue'
import { hangThanhVienService } from '../../services/hangThanhVienService'
import HangPill from '../common/HangPill.vue'
import { formatMoney } from '../../utils/format'
import { hoiXacNhan } from '../../composables/useXacNhan'
import { useToast } from '../../composables/useToast'

const d = ref(null)
onMounted(async () => {
  try {
    const kq = await hangThanhVienService.cuaToi()
    if (kq?.bat === true) d.value = kq
  } catch {
    d.value = null
  }
})

// Đổi điểm lấy phiếu giảm giá cá nhân (d.doiDiem = null khi cửa hàng không cho đổi)
const toast = useToast()
const dangDoi = ref(0)
const phieuVuaDoi = ref('')
const so = (n) => Number(n || 0).toLocaleString('vi-VN')
async function doi(g) {
  if (dangDoi.value) return
  const ok = await hoiXacNhan({
    title: `Đổi ${so(g.diem)} điểm?`,
    message: `Bạn nhận một phiếu giảm ${formatMoney(g.giam)} cho đơn từ ${formatMoney(g.donToiThieu)}, dùng trong ${d.value.doiDiem.soNgayHan} ngày. Điểm đã đổi không lấy lại được, kể cả khi phiếu hết hạn.`,
    confirmText: 'Đổi điểm',
  })
  if (!ok) return
  dangDoi.value = g.diem
  try {
    const kq = await hangThanhVienService.doiDiem(g.diem)
    phieuVuaDoi.value = kq.maPhieu
    d.value = kq
    toast.success(`Bạn nhận được phiếu ${kq.maPhieu}.`, 'Đổi điểm thành công')
  } catch (e) {
    toast.error(e.message || 'Không đổi được điểm. Vui lòng thử lại.')
  } finally {
    dangDoi.value = 0
  }
}

const phanTram = computed(() => {
  const t = d.value?.tiepTheo
  return t ? Math.min(100, Math.floor((d.value.chiTieu / t.tuTien) * 100)) : 100
})
</script>

<template>
  <section v-if="d" class="card border-0 shadow-sm rounded-4 p-4 mb-4" data-testid="the-hang">
    <div class="d-flex flex-wrap align-items-center justify-content-between gap-2 mb-3">
      <h5 class="fw-bold mb-0 text-dark d-flex align-items-center gap-2"><i class="bi bi-award-fill text-primary"></i> Hạng thành viên</h5>
      <HangPill :ma="d.maHang" :ten="d.tenHang" />
    </div>
    <p class="mb-2">
      <template v-if="d.xet12Thang">12 tháng gần nhất bạn</template><template v-else>Bạn</template> có {{ d.tongDon }} đơn hoàn thành, {{ formatMoney(d.chiTieu) }} tiền hàng.
      Điểm tích lũy: <strong>{{ so(d.diem) }} điểm</strong>.
    </p>
    <div class="progress mb-2" role="progressbar" :aria-valuenow="phanTram" aria-valuemin="0" aria-valuemax="100" aria-label="Tiến độ lên hạng" style="height: 8px">
      <div class="progress-bar" :style="{ width: `${phanTram}%` }"></div>
    </div>
    <p class="small text-muted mb-3" data-testid="the-hang-tiep">
      <template v-if="d.tiepTheo">Mua thêm {{ formatMoney(d.tiepTheo.conThieu) }} để lên hạng {{ d.tiepTheo.tenHang }}.</template>
      <template v-else>Bạn đang ở hạng cao nhất.</template>
    </p>
    <ul class="small text-secondary ps-3 mb-2">
      <li v-for="h in d.cacHang" :key="h.ma" :class="{ 'fw-bold text-dark': h.ma === d.maHang }">
        {{ h.ten }} (từ {{ formatMoney(h.tuTien) }}): phiếu giảm {{ h.phanTram }}%, tối đa {{ formatMoney(h.giamToiDa) }}<template v-if="h.donToiThieu">, đơn từ {{ formatMoney(h.donToiThieu) }}</template>
      </li>
    </ul>
    <p class="small text-muted mb-0">
      {{ formatMoney(d.tienMotDiem) }} tiền hàng được 1 điểm, điểm không đổi ra tiền mặt. Cửa hàng phát phiếu ưu đãi theo từng đợt, mỗi tháng tối đa 1 phiếu cho một hạng.
    </p>

    <div v-if="d.doiDiem" class="border-top mt-3 pt-3" data-testid="doi-diem">
      <h6 class="fw-bold mb-1">Đổi điểm lấy phiếu giảm giá</h6>
      <p class="small text-secondary mb-3">
        Còn <strong class="text-dark" data-testid="diem-con">{{ so(d.doiDiem.diemConLai) }} điểm</strong> để đổi<template v-if="d.doiDiem.diemDaDoi">, đã đổi {{ so(d.doiDiem.diemDaDoi) }} điểm</template>. Đổi điểm không làm tụt hạng.
      </p>
      <ul class="dd-ds">
        <li v-for="g in d.doiDiem.goi" :key="g.diem">
          <div>
            <strong>Giảm {{ formatMoney(g.giam) }}</strong>
            <div class="small text-secondary">Đơn từ {{ formatMoney(g.donToiThieu) }}</div>
          </div>
          <button type="button" class="btn btn-sm rounded-pill px-3" :class="g.duDiem ? 'btn-primary' : 'btn-light'" :disabled="!g.duDiem || !!dangDoi" :data-diem="g.diem" @click="doi(g)">
            {{ dangDoi === g.diem ? 'Đang đổi…' : `${so(g.diem)} điểm` }}
          </button>
        </li>
      </ul>
      <p v-if="phieuVuaDoi" class="alert alert-success py-2 small mt-3 mb-0" data-testid="phieu-vua-doi">
        Phiếu <strong>{{ phieuVuaDoi }}</strong> đã sẵn sàng, chọn ở trang thanh toán hoặc xem ở <RouterLink to="/shop/uu-dai">Ưu đãi</RouterLink>.
      </p>
    </div>
  </section>
</template>

<style scoped>
.dd-ds {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(250px, 1fr));
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.dd-ds li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 14px;
}
.dd-ds li > * {
  white-space: nowrap;
}
</style>
