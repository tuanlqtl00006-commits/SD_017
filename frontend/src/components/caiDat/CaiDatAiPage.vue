<script setup>
// Cài đặt → Trợ lý AI (chỉ Quản lý): Claude API đang chạy hay lỗi gì, hôm nay dùng bao nhiêu câu, nút gọi thử.
// Khóa API chỉ sửa trong file claude.properties trên máy chủ, không nhập ở đây.
import { computed, onMounted, ref } from 'vue'
import { aiService } from '../../services/aiService'
import { formatNgayGio } from '../../utils/format'

const tt = ref(null)
const loiTai = ref('')
const dangThu = ref(false)

async function tai() {
  try {
    tt.value = await aiService.trangThai()
    loiTai.value = ''
  } catch (e) {
    loiTai.value = e.message || 'Không đọc được trạng thái trợ lý AI.'
  }
}
onMounted(tai)

async function thu() {
  dangThu.value = true
  try {
    tt.value = await aiService.thu()
    loiTai.value = ''
  } catch (e) {
    loiTai.value = e.message || 'Chưa gọi thử được.'
  } finally {
    dangThu.value = false
  }
}

const hetLuot = computed(() => tt.value && tt.value.daDungHomNay >= tt.value.toiDaMoiNgay)
const nhan = computed(() => {
  const t = tt.value
  if (!t.bat) return { chu: 'Chưa có khóa API', lop: 'ad-pill-gray' }
  if (t.loi) return { chu: 'Đang lỗi', lop: 'ad-pill-red' }
  if (hetLuot.value) return { chu: 'Hết lượt hôm nay', lop: 'ad-pill-amber' }
  return t.chayDuocLuc ? { chu: 'Đang chạy', lop: 'ad-pill-green' } : { chu: 'Có khóa, chưa gọi lần nào', lop: 'ad-pill-blue' }
})
</script>

<template>
  <div class="ad-page">
    <section class="ad-card" style="max-width: 820px">
      <header class="ad-list-head">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-stars"></i></span>
          <div>
            <h2 class="ad-card-title">Trợ lý AI (Claude API)</h2>
            <p class="ad-card-sub">Trả lời khách trong khung chat và viết nháp mô tả sản phẩm</p>
          </div>
        </div>
        <span v-if="tt" class="ad-pill" :class="nhan.lop" data-testid="ai-nhan">{{ nhan.chu }}</span>
      </header>

      <p v-if="loiTai" class="ad-error mt-3" role="alert">{{ loiTai }}</p>
      <div v-if="!tt && !loiTai" class="ad-empty">Đang tải…</div>

      <template v-if="tt?.bat">
        <dl class="ai-ds">
          <dt>Mô hình</dt>
          <dd>{{ tt.moHinh }}</dd>
          <dt>Đã dùng hôm nay</dt>
          <dd data-testid="ai-luot">{{ tt.daDungHomNay }} / {{ tt.toiDaMoiNgay }} câu</dd>
          <dt>Lần chạy được gần nhất</dt>
          <dd>{{ tt.chayDuocLuc ? formatNgayGio(tt.chayDuocLuc) : 'Chưa có từ lúc bật máy chủ' }}</dd>
          <template v-if="tt.loi">
            <dt>Lỗi gần nhất</dt>
            <dd class="text-danger" data-testid="ai-loi">{{ tt.loi }} <span class="text-muted">({{ formatNgayGio(tt.loiLuc) }})</span></dd>
          </template>
        </dl>
        <button type="button" class="ad-btn ad-btn-primary" :disabled="dangThu || hetLuot" data-testid="ai-thu" @click="thu">
          <span v-if="dangThu" class="spinner-border spinner-border-sm" aria-hidden="true"></span>
          <i v-else class="bi bi-plug" aria-hidden="true"></i> {{ dangThu ? 'Đang gọi thử…' : 'Thử kết nối' }}
        </button>
        <p class="ad-hint mt-2 mb-0">Gọi thử tính là một câu. Khi AI lỗi hoặc hết lượt, khung chat vẫn trả lời khách theo luật viết sẵn.</p>
      </template>

      <template v-else-if="tt">
        <p class="mt-3 mb-2">Khung chat đang trả lời theo luật viết sẵn. Để dùng Claude:</p>
        <ol class="ai-buoc" data-testid="ai-huong-dan">
          <li>Vào <b>platform.claude.com</b>, nạp tiền ở mục Billing rồi tạo khóa ở mục API keys. API tính tiền theo lượt, riêng với gói claude.ai.</li>
          <li>Mở <code>backend/src/main/resources/claude.properties</code> (chưa có thì chép từ <code>claude.properties.example</code>), dán khóa vào sau <code>app.ai.khoa=</code></li>
          <li>Chạy lại backend, mở lại trang này và bấm Thử kết nối.</li>
        </ol>
      </template>

      <p v-if="tt" class="ad-hint mt-3 mb-0">
        Gửi tới Claude: câu khách hỏi, vài lượt chat gần nhất và dữ liệu cửa hàng đang công khai (sản phẩm, giá, khuyến mãi, chính sách).
        Số điện thoại, email và dãy số dài trong câu chat được che trước khi gửi. Đơn hàng, doanh thu, thông tin khách không gửi.
      </p>
    </section>
  </div>
</template>

<style scoped>
.ai-ds {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: 8px 24px;
  margin: 1rem 0;
}
.ai-ds dt {
  font-weight: 500;
  color: #64748b;
}
.ai-ds dd {
  margin: 0;
  overflow-wrap: anywhere;
}
.ai-buoc {
  padding-left: 1.2rem;
}
.ai-buoc li {
  margin-bottom: 6px;
}
</style>
