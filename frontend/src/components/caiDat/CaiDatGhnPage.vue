<script setup>
// Cài đặt → Giao Hàng Nhanh (chỉ Quản lý): đã nối chưa, môi trường thử hay thật, thử kết nối. Token chỉ sửa trong ghn.properties trên máy chủ.
import { onMounted, ref } from 'vue'
import api from '../../services/api'

const tt = ref(null)
const loi = ref('')
const ketQua = ref('')
const dangThu = ref(false)
onMounted(async () => {
  try {
    tt.value = (await api.get('/cai-dat/ghn')).data
  } catch (e) {
    loi.value = e.message || 'Không đọc được trạng thái kết nối GHN.'
  }
})
async function thu() {
  dangThu.value = true
  loi.value = ketQua.value = ''
  try {
    const { data } = await api.get('/cai-dat/ghn/thu')
    ketQua.value = `Kết nối được: GHN trả về ${data.soTinh} tỉnh, thành.`
  } catch (e) {
    loi.value = e.message || 'Chưa kết nối được GHN.'
  } finally {
    dangThu.value = false
  }
}
</script>

<template>
  <div class="ad-page">
    <section class="ad-card" style="max-width: 820px">
      <header class="ad-list-head">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-truck"></i></span>
          <div>
            <h2 class="ad-card-title">Giao Hàng Nhanh</h2>
            <p class="ad-card-sub">Gửi đơn sang GHN và tự đổi trạng thái đơn theo GHN</p>
          </div>
        </div>
        <span v-if="tt" class="ad-pill" :class="!tt.bat ? 'ad-pill-gray' : tt.moiTruongThu ? 'ad-pill-amber' : 'ad-pill-green'" data-testid="ghn-nhan">
          {{ !tt.bat ? 'Chưa nối' : tt.moiTruongThu ? 'Môi trường thử' : 'Giao thật' }}
        </span>
      </header>
      <div v-if="!tt && !loi" class="ad-empty">Đang tải…</div>

      <template v-if="tt?.bat">
        <p class="mt-3">
          {{ tt.moiTruongThu ? 'Đơn gửi đi là đơn thử, không có người tới lấy hàng và không mất phí.' : 'Đơn gửi đi là đơn thật: GHN tới lấy hàng và tính phí cho cửa hàng.' }}
        </p>
        <button type="button" class="ad-btn ad-btn-primary" :disabled="dangThu" data-testid="ghn-thu" @click="thu">
          <span v-if="dangThu" class="spinner-border spinner-border-sm" aria-hidden="true"></span>
          <i v-else class="bi bi-plug" aria-hidden="true"></i> Thử kết nối
        </button>
        <p v-if="ketQua" class="text-success mt-2 mb-0" role="status">{{ ketQua }}</p>
        <ul class="mt-3 mb-0 ps-3">
          <li>Ở chi tiết hóa đơn, đơn Đã xác nhận hoặc Chờ giao hàng có nút <b>Gửi Giao Hàng Nhanh</b>.</li>
          <li>Máy chủ tự hỏi GHN mỗi 10 phút. Khi web đã đưa lên mạng, khai thêm địa chỉ <code>/api/cua-hang/webhook/ghn</code> ở trang Webhook của GHN để nhận ngay.</li>
          <li>GHN giao xong thì đơn sang Đã giao hàng. Tiền COD vẫn do nhân viên xác nhận khi GHN chuyển trả.</li>
        </ul>
      </template>
      <template v-else-if="tt">
        <p class="mt-3 mb-2">Nhân viên đang đổi trạng thái giao hàng bằng tay. Để nối GHN:</p>
        <ol class="ps-3 mb-0" data-testid="ghn-huong-dan">
          <li>Đăng ký ở <b>developer.ghn.dev</b> (để thử) hoặc <b>developer.ghn.vn</b> (giao thật), tạo cửa hàng với đúng địa chỉ lấy hàng, lấy Token và ShopId.</li>
          <li>Chép <code>ghn.properties.example</code> trong <code>backend/src/main/resources</code> thành <code>ghn.properties</code>, điền Token và ShopId.</li>
          <li>Chạy lại backend, mở lại trang này và bấm Thử kết nối.</li>
        </ol>
      </template>
      <p v-if="loi" class="ad-error mt-2 mb-0" role="alert">{{ loi }}</p>
    </section>
  </div>
</template>
