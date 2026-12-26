<script setup>
// Gợi ý nhập hàng (chỉ Quản lý, backend GoiYNhapHangService): từ số đã bán gần đây, tồn kho còn đủ bán mấy ngày và nên nhập thêm bao nhiêu.
// Chỉ để xem và xuất Excel; nhập hàng xong vẫn sửa số lượng tồn ở màn Biến thể sản phẩm như cũ.
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import api from '../../services/api'
import FilterCard from '../common/FilterCard.vue'
import Select2 from '../common/Select2.vue'
import BasePagination from '../common/BasePagination.vue'
import { usePagination } from '../../composables/usePagination'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { exportExcel } from '../../utils/exportExcel'
import { formatMoney, formatNgayGio } from '../../utils/format'

const NHOM = {
  GAP: { ten: 'Cần nhập gấp', lop: 'ad-pill-red', moTa: 'Đang bán được, còn đủ bán tối đa 7 ngày' },
  NEN_NHAP: { ten: 'Nên nhập', lop: 'ad-pill-amber', moTa: 'Không đủ bán tới hạn đã chọn' },
  DU: { ten: 'Đủ hàng', lop: 'ad-pill-green', moTa: 'Đủ bán tới hạn đã chọn' },
  KHONG_BAN: { ten: 'Tồn chưa bán', lop: 'ad-pill-blue', moTa: 'Còn hàng, không bán được cái nào trong thời gian xem' },
  HET: { ten: 'Hết, chưa bán', lop: 'ad-pill-gray', moTa: 'Hết hàng, không bán được cái nào trong thời gian xem' },
}
const DS_SO_NGAY = [7, 30, 60, 90, 180].map((n) => ({ value: n, label: `${n} ngày gần nhất` }))
const DS_DU_TRU = [7, 15, 30, 45, 60, 90].map((n) => ({ value: n, label: `${n} ngày tới` }))

const loc = reactive({ soNgay: 90, duTru: 30, nhom: '', tuKhoa: '' })
const kq = ref({ ds: [] })
const dangTai = ref(true)
const loiTai = ref('')
let lan = 0

async function tai() {
  const nay = ++lan
  try {
    const d = (await api.get('/thong-ke/goi-y-nhap-hang', { params: { soNgay: loc.soNgay, duTru: loc.duTru } })).data
    if (nay !== lan) return
    kq.value = d
    loiTai.value = ''
  } catch (e) {
    if (nay === lan) loiTai.value = e.message || 'Không tải được gợi ý nhập hàng.'
  } finally {
    if (nay === lan) dangTai.value = false
  }
}
onMounted(tai)
watch(() => [loc.soNgay, loc.duTru], tai)
useAutoRefresh(tai, 3000, { chuDe: ['san-pham', 'ton-kho', 'hoa-don'] })

const boDau = (s) => String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/gi, 'd').toLowerCase()
const theoTuKhoa = computed(() => {
  const tu = boDau(loc.tuKhoa).trim().split(/\s+/).filter(Boolean)
  return kq.value.ds.filter((x) => {
    const chuoi = boDau(`${x.ma} ${x.tenSanPham} ${x.thuongHieu} ${x.phanLoai}`)
    return tu.every((t) => chuoi.includes(t))
  })
})
const dem = computed(() => {
  const d = Object.fromEntries(Object.keys(NHOM).map((k) => [k, 0]))
  for (const x of theoTuKhoa.value) d[x.nhom]++
  return d
})
const ds = computed(() => (loc.nhom ? theoTuKhoa.value.filter((x) => x.nhom === loc.nhom) : theoTuKhoa.value))
const tongNhap = computed(() => ds.value.reduce((s, x) => s + x.nenNhap, 0))
const { page, pageSize, total, items } = usePagination(ds, 10)
watch(() => [loc.nhom, loc.tuKhoa], () => (page.value = 1))

// Hàng tồn chưa bán: mở form Thêm đợt giảm giá đã chọn sẵn các biến thể đang lọc. Chưa lưu gì cho tới khi quản lý bấm tạo đợt.
const router = useRouter()
const taoDot = () => router.push({ path: '/dot-giam-gia/them', query: { bienThe: ds.value.map((x) => x.id).join(',') } })

const conDu = (x) => (x.conDuNgay === null ? '—' : x.tonKho <= 0 ? 'Đã hết' : `${x.conDuNgay} ngày`)

function xuat() {
  exportExcel({
    filename: `goi-y-nhap-hang_${kq.value.denNgay}.xlsx`,
    sheetName: 'Gợi ý nhập hàng',
    columns: [
      { header: 'Mã biến thể', key: 'ma', width: 16 },
      { header: 'Sản phẩm', key: 'tenSanPham', width: 36 },
      { header: 'Thương hiệu', key: 'thuongHieu', width: 16 },
      { header: 'Phân loại', key: 'phanLoai', width: 24 },
      { header: 'Giá bán', key: 'giaBan', width: 14, money: true },
      { header: 'Tồn kho', key: 'tonKho', width: 10 },
      { header: `Đã bán ${kq.value.soNgay} ngày`, key: 'daBan', width: 16 },
      { header: 'Còn đủ bán (ngày)', key: 'conDuNgay', width: 18 },
      { header: `Nên nhập cho ${kq.value.duTru} ngày`, key: 'nenNhap', width: 22 },
      { header: 'Nhóm', key: 'nhom', width: 16 },
      { header: 'Bán gần nhất', key: 'banCuoi', width: 20 },
    ],
    rows: ds.value.map((x) => ({ ...x, nhom: NHOM[x.nhom].ten, banCuoi: x.banCuoi ? formatNgayGio(x.banCuoi) : 'Chưa bán' })),
  })
}
</script>

<template>
  <div class="ad-page">
    <FilterCard>
      <div class="ad-filter-grid">
        <div>
          <label class="ad-label" for="nh-tim">Tìm kiếm</label>
          <div class="ad-affix">
            <i class="bi bi-search" aria-hidden="true"></i>
            <input id="nh-tim" v-model.trim="loc.tuKhoa" type="text" class="form-control ad-control" placeholder="Mã biến thể, tên hoặc thương hiệu" autocomplete="off" />
          </div>
        </div>
        <div>
          <label class="ad-label" for="nh-ngay">Tính theo số bán</label>
          <Select2 id="nh-ngay" v-model="loc.soNgay" :options="DS_SO_NGAY" class="ad-control" />
        </div>
        <div>
          <label class="ad-label" for="nh-du">Muốn đủ hàng bán</label>
          <Select2 id="nh-du" v-model="loc.duTru" :options="DS_DU_TRU" class="ad-control" />
        </div>
      </div>
      <template #actions>
        <button type="button" class="ad-btn" :disabled="!ds.length" data-testid="nh-xuat" @click="xuat"><i class="bi bi-file-earmark-excel" aria-hidden="true"></i> Xuất Excel</button>
      </template>
    </FilterCard>

    <section class="ad-card">
      <header class="ad-list-head">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-clipboard-data"></i></span>
          <div>
            <h2 class="ad-card-title">Gợi ý nhập hàng</h2>
            <p class="ad-card-sub" data-testid="nh-tong">{{ total }} biến thể, nên nhập tổng {{ tongNhap.toLocaleString('vi-VN') }} sản phẩm</p>
          </div>
        </div>
      </header>

      <div class="nh-nhom" role="group" aria-label="Lọc theo nhóm">
        <button type="button" class="ad-btn" :class="{ 'ad-btn-primary': !loc.nhom }" :aria-pressed="!loc.nhom" @click="loc.nhom = ''">Tất cả ({{ theoTuKhoa.length }})</button>
        <button v-for="(n, k) in NHOM" :key="k" type="button" class="ad-btn" :class="{ 'ad-btn-primary': loc.nhom === k }" :aria-pressed="loc.nhom === k" :title="n.moTa" :data-nhom="k" @click="loc.nhom = loc.nhom === k ? '' : k">
          {{ n.ten }} ({{ dem[k] }})
        </button>
      </div>

      <div v-if="loc.nhom === 'KHONG_BAN' && ds.length" class="nh-dot">
        <span>{{ ds.length }} biến thể còn hàng mà {{ kq.soNgay }} ngày qua không bán được cái nào.</span>
        <button type="button" class="ad-btn ad-btn-primary" data-testid="nh-tao-dot" @click="taoDot"><i class="bi bi-tag" aria-hidden="true"></i> Tạo đợt giảm giá cho {{ ds.length }} biến thể này</button>
      </div>

      <div v-if="dangTai" class="ad-empty">Đang tải dữ liệu…</div>
      <div v-else-if="loiTai" class="ad-empty">{{ loiTai }}</div>
      <template v-else>
        <div class="ad-table-wrap">
          <div class="ad-table-scroll">
            <table class="ad-table" data-testid="nh-bang">
              <thead>
                <tr>
                  <th>Biến thể</th>
                  <th>Giá bán</th>
                  <th class="text-center">Tồn kho</th>
                  <th class="text-center">Đã bán {{ kq.soNgay }} ngày</th>
                  <th class="text-center">Còn đủ bán</th>
                  <th class="text-center">Nên nhập</th>
                  <th>Nhóm</th>
                  <th>Bán gần nhất</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="x in items" :key="x.id" :data-ma="x.ma">
                  <td>
                    <div class="fw-semibold">{{ x.tenSanPham }}</div>
                    <small class="text-muted">{{ [x.ma, x.phanLoai].filter(Boolean).join(' · ') }}</small>
                  </td>
                  <td class="ad-nowrap">{{ formatMoney(x.giaBan) }}</td>
                  <td class="text-center">{{ x.tonKho }}</td>
                  <td class="text-center">{{ x.daBan }}</td>
                  <td class="text-center ad-nowrap">{{ conDu(x) }}</td>
                  <td class="text-center fw-bold">{{ x.nenNhap || '—' }}</td>
                  <td class="ad-nowrap"><span class="ad-pill" :class="NHOM[x.nhom].lop" :title="NHOM[x.nhom].moTa">{{ NHOM[x.nhom].ten }}</span></td>
                  <td class="ad-nowrap">{{ x.banCuoi ? formatNgayGio(x.banCuoi) : 'Chưa bán' }}</td>
                </tr>
                <tr v-if="!items.length"><td colspan="8"><div class="ad-empty">Không có biến thể nào khớp bộ lọc.</div></td></tr>
              </tbody>
            </table>
          </div>
        </div>
        <BasePagination v-if="total > pageSize" v-model:page="page" :page-size="pageSize" :total="total" />
        <p class="ad-hint mt-3 mb-0">
          Nên nhập = số bán trung bình mỗi ngày × số ngày muốn đủ hàng − tồn kho. Tính các đơn từ Đã xác nhận đến Hoàn thành, không tính đơn hủy, hoàn tiền.
          Đây là số trung bình, chưa tính mùa vụ, đợt giảm giá sắp tới hay hàng đã đặt mà chưa về.
        </p>
      </template>
    </section>
  </div>
</template>

<style scoped>
.nh-nhom {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 1rem 0;
}
.nh-dot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 16px;
  margin-bottom: 1rem;
}
</style>
