<script setup>
// So sánh tối đa 3 vợt cạnh nhau. Chỉ đặt thông số thật trong CSDL cạnh nhau, không chấm điểm, không nói vợt nào tốt hơn.
import { computed, onMounted, ref } from 'vue'
import { cuaHangService } from '../../services/cuaHangService'
import { useSanPhamLuu } from '../../composables/useSanPhamLuu'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { giaTriThuocTinh } from '../../utils/danhMuc'
import { formatMoney } from '../../utils/format'

const { luu, doiSoSanh, xoaSoSanh } = useSanPhamLuu()
const dangTai = ref(true)
const tatCa = ref([])
const chiKhacNhau = ref(false)

async function tai() {
  tatCa.value = (await cuaHangService.getDanhSachSanPham()) || []
}
onMounted(async () => {
  try {
    await tai()
  } finally {
    dangTai.value = false
  }
})
useAutoRefresh(tai, 3000, { chuKyMs: 60_000, chuDe: ['san-pham', 'ton-kho', 'giam-gia'] })

const ds = computed(() => luu.soSanh.map((x) => tatCa.value.find((s) => s.id === x.id)).filter(Boolean))
const gom = (sp, cot) => [...new Set((sp.bienThe || []).map((b) => giaTriThuocTinh(b[cot])).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'vi')).join(', ')
const DONG = [
  { ten: 'Thương hiệu', lay: (s) => s.brandName },
  { ten: 'Xuất xứ', lay: (s) => s.xuatXu },
  { ten: 'Chất liệu thân vợt', lay: (s) => s.chatLieu },
  { ten: 'Độ cứng thân', lay: (s) => s.doCung },
  { ten: 'Điểm cân bằng', lay: (s) => s.diemCanBang },
  { ten: 'Trọng lượng', lay: (s) => gom(s, 'trongLuong') },
  { ten: 'Chu vi cán', lay: (s) => gom(s, 'chuVi') },
  { ten: 'Màu sắc', lay: (s) => gom(s, 'tenMau') },
  { ten: 'Tồn kho', lay: (s) => (s.tongSoLuongTon > 0 ? `Còn ${s.tongSoLuongTon} sản phẩm` : 'Hết hàng') },
]
const dong = computed(() =>
  DONG.map((d) => {
    const gt = ds.value.map((s) => d.lay(s) || '—')
    return { ten: d.ten, gt, khac: new Set(gt).size > 1 }
  }).filter((d) => !chiKhacNhau.value || d.khac),
)
</script>

<template>
  <div class="py-4">
    <div class="vnb-container">
      <nav aria-label="breadcrumb" class="mb-3">
        <ol class="breadcrumb mb-0 small">
          <li class="breadcrumb-item"><RouterLink to="/shop">Trang chủ</RouterLink></li>
          <li class="breadcrumb-item"><RouterLink to="/shop/san-pham">Sản phẩm</RouterLink></li>
          <li class="breadcrumb-item active" aria-current="page">So sánh</li>
        </ol>
      </nav>
      <div class="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-3">
        <h1 class="ss-tieu-de">So sánh sản phẩm</h1>
        <div v-if="ds.length" class="d-flex align-items-center gap-3">
          <label class="form-check m-0 small"><input v-model="chiKhacNhau" type="checkbox" class="form-check-input" data-testid="ss-chi-khac" /> Chỉ hiện điểm khác nhau</label>
          <button type="button" class="btn btn-outline-secondary btn-sm rounded-pill px-3" @click="xoaSoSanh">Xóa hết</button>
        </div>
      </div>

      <div v-if="dangTai" class="ss-trong">Đang tải sản phẩm…</div>
      <div v-else-if="ds.length < 2" class="ss-trong" data-testid="ss-trong">
        <p class="mb-3">{{ ds.length ? 'Chọn thêm ít nhất 1 sản phẩm nữa để so sánh.' : 'Chưa có sản phẩm nào để so sánh. Bấm nút so sánh trên 2 hoặc 3 sản phẩm.' }}</p>
        <RouterLink to="/shop/san-pham" class="btn btn-primary rounded-pill px-4">Chọn sản phẩm</RouterLink>
      </div>
      <div v-else class="ss-khung">
        <table class="ss-bang" data-testid="ss-bang">
          <thead>
            <tr>
              <th scope="col"><span class="visually-hidden">Thông số</span></th>
              <th v-for="s in ds" :key="s.id" scope="col">
                <button type="button" class="ss-bo" :aria-label="`Bỏ ${s.ten} khỏi so sánh`" @click="doiSoSanh(s)"><i class="bi bi-x-lg" aria-hidden="true"></i></button>
                <RouterLink :to="`/shop/san-pham/${s.id}`" class="ss-sp">
                  <span class="ss-anh"><img v-if="s.anhChinh" :src="s.anhChinh" :alt="s.ten" /></span>
                  <span class="ss-ten">{{ s.ten }}</span>
                </RouterLink>
                <div class="ss-gia" :class="{ 'is-giam': s.originalPrice > s.minPrice }">
                  {{ s.minPrice ? formatMoney(s.minPrice) : 'Liên hệ' }}
                  <del v-if="s.originalPrice > s.minPrice">{{ formatMoney(s.originalPrice) }}</del>
                </div>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="d in dong" :key="d.ten" :class="{ khac: d.khac }">
              <th scope="row">{{ d.ten }}</th>
              <td v-for="(g, i) in d.gt" :key="i">{{ g }}</td>
            </tr>
            <tr v-if="!dong.length"><th scope="row"></th><td :colspan="ds.length">Các sản phẩm này có thông số giống nhau.</td></tr>
            <tr>
              <th scope="row"></th>
              <td v-for="s in ds" :key="s.id"><RouterLink :to="`/shop/san-pham/${s.id}`" class="btn btn-primary btn-sm rounded-pill px-3">Chọn mua</RouterLink></td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-if="ds.length > 1" class="small text-secondary mt-3 mb-0">
        Dòng tô xanh là thông số khác nhau. Chưa rõ nên chọn loại nào, xem <RouterLink :to="{ path: '/shop/huong-dan', query: { tab: 'chon-vot' } }">hướng dẫn chọn vợt</RouterLink>.
      </p>
    </div>
  </div>
</template>

<style scoped>
.ss-tieu-de {
  margin: 0;
  font-size: 1.7rem;
  font-weight: 800;
  letter-spacing: -0.02em;
}
.ss-trong,
.ss-khung {
  background: #fff;
  border: 1px solid #eef0f4;
  border-radius: 20px;
}
.ss-trong {
  padding: 48px 20px;
  text-align: center;
  color: #64748b;
}
.ss-khung {
  overflow-x: auto;
}
.ss-bang {
  width: 100%;
  min-width: 620px;
  table-layout: fixed;
  border-collapse: collapse;
}
.ss-bang th,
.ss-bang td {
  padding: 13px 18px;
  text-align: left;
  vertical-align: top;
  border-bottom: 1px solid #eef0f4;
}
.ss-bang tbody tr:last-child > * {
  border-bottom: 0;
}
.ss-bang tbody th {
  font-size: 0.88rem;
  font-weight: 600;
  color: #64748b;
}
.ss-bang tr > :first-child {
  width: 170px;
}
.ss-bang thead th {
  position: relative;
}
.ss-bang .khac td {
  font-weight: 600;
  background: #eff6ff;
}
.ss-bo {
  position: absolute;
  top: 12px;
  right: 12px;
  z-index: 1;
  color: #64748b;
  background: none;
  border: 0;
}
.ss-sp {
  display: block;
  color: inherit;
  text-decoration: none;
}
.ss-anh {
  display: grid;
  place-items: center;
  height: 170px;
  margin-bottom: 10px;
  padding: 12px;
  background: #f3f4f6;
  border-radius: 14px;
}
.ss-anh img {
  max-width: 100%;
  max-height: 146px;
  object-fit: contain;
  mix-blend-mode: multiply;
}
.ss-ten {
  font-size: 0.98rem;
  font-weight: 700;
}
.ss-gia {
  margin-top: 6px;
  font-weight: 800;
}
.ss-gia.is-giam {
  color: #e11d48;
}
.ss-gia del {
  margin-left: 6px;
  font-size: 0.82rem;
  font-weight: 500;
  color: #94a3b8;
}
</style>
