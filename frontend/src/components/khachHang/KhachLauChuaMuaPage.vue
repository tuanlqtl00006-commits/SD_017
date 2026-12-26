<script setup>
// Khách lâu chưa mua (chỉ Quản lý, backend KhachLauChuaMuaService): khách từng mua nhưng đã N ngày không có đơn mới.
// Xem, xuất Excel, hoặc mở form Thêm phiếu giảm giá đã chọn sẵn các khách đang lọc. Trang này không tự gửi gì cho khách.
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
import { matchesWords } from '../../utils/text'

const DS_SO_NGAY = [30, 60, 90, 180, 365].map((n) => ({ value: n, label: `Từ ${n} ngày trở lên` }))

const router = useRouter()
const loc = reactive({ soNgay: 90, tuKhoa: '' })
const kq = ref({ ds: [] })
const dangTai = ref(true)
const loiTai = ref('')
let lan = 0

async function tai() {
  const nay = ++lan
  try {
    const d = (await api.get('/thong-ke/khach-lau-chua-mua', { params: { soNgay: loc.soNgay } })).data
    if (nay !== lan) return
    kq.value = d
    loiTai.value = ''
  } catch (e) {
    if (nay === lan) loiTai.value = e.message || 'Không tải được danh sách khách.'
  } finally {
    if (nay === lan) dangTai.value = false
  }
}
onMounted(tai)
watch(() => loc.soNgay, tai)
useAutoRefresh(tai, 3000, { chuDe: ['khach-hang', 'hoa-don'] })

const ds = computed(() => kq.value.ds.filter((k) => matchesWords([k.ma, k.hoTen, k.sdt, k.email].filter(Boolean).join(' '), loc.tuKhoa)))
const tongChi = computed(() => ds.value.reduce((s, k) => s + k.chiTieu, 0))
const { page, pageSize, total, items } = usePagination(ds, 10)
watch(() => loc.tuKhoa, () => (page.value = 1))

const tangPhieu = () => router.push({ path: '/phieu-giam-gia/them', query: { khach: ds.value.map((k) => k.id).join(',') } })

function xuat() {
  exportExcel({
    filename: `khach-lau-chua-mua_${kq.value.denNgay}.xlsx`,
    sheetName: 'Khách lâu chưa mua',
    columns: [
      { header: 'Mã khách', key: 'ma', width: 12 },
      { header: 'Họ và tên', key: 'hoTen', width: 26 },
      { header: 'Số điện thoại', key: 'sdt', width: 16 },
      { header: 'Email', key: 'email', width: 30 },
      { header: 'Số đơn hoàn thành', key: 'soDon', width: 18 },
      { header: 'Tổng chi tiêu', key: 'chiTieu', width: 16, money: true },
      { header: 'Mua gần nhất', key: 'muaCuoi', width: 20 },
      { header: 'Số ngày chưa mua lại', key: 'soNgay', width: 20 },
    ],
    rows: ds.value.map((k) => ({ ...k, muaCuoi: formatNgayGio(k.muaCuoi) })),
  })
}
</script>

<template>
  <div class="ad-page">
    <FilterCard>
      <div class="ad-filter-grid">
        <div>
          <label class="ad-label" for="klm-tim">Tìm kiếm</label>
          <div class="ad-affix">
            <i class="bi bi-search" aria-hidden="true"></i>
            <input id="klm-tim" v-model.trim="loc.tuKhoa" type="text" class="form-control ad-control" placeholder="Mã, tên, số điện thoại hoặc email" autocomplete="off" />
          </div>
        </div>
        <div>
          <label class="ad-label" for="klm-ngay">Chưa mua lại</label>
          <Select2 id="klm-ngay" v-model="loc.soNgay" :options="DS_SO_NGAY" class="ad-control" />
        </div>
      </div>
      <template #actions>
        <button type="button" class="ad-btn" :disabled="!ds.length" data-testid="klm-xuat" @click="xuat"><i class="bi bi-file-earmark-excel" aria-hidden="true"></i> Xuất Excel</button>
        <button type="button" class="ad-btn ad-btn-primary" :disabled="!ds.length" data-testid="klm-tang" @click="tangPhieu">
          <i class="bi bi-ticket-detailed" aria-hidden="true"></i> Tạo phiếu tặng {{ ds.length }} khách này
        </button>
      </template>
    </FilterCard>

    <section class="ad-card">
      <header class="ad-list-head">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-person-dash"></i></span>
          <div>
            <h2 class="ad-card-title">Khách lâu chưa mua</h2>
            <p class="ad-card-sub" data-testid="klm-tong">{{ total }} khách, trước đây đã chi tổng {{ formatMoney(tongChi) }}</p>
          </div>
        </div>
      </header>

      <div v-if="dangTai" class="ad-empty">Đang tải dữ liệu…</div>
      <div v-else-if="loiTai" class="ad-empty">{{ loiTai }}</div>
      <template v-else>
        <div class="ad-table-wrap mt-3">
          <div class="ad-table-scroll">
            <table class="ad-table" data-testid="klm-bang">
              <thead>
                <tr>
                  <th>Khách hàng</th>
                  <th>Liên hệ</th>
                  <th class="text-center">Số đơn</th>
                  <th>Tổng chi tiêu</th>
                  <th>Mua gần nhất</th>
                  <th class="text-center">Chưa mua lại</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="k in items" :key="k.id" :data-khach="k.id">
                  <td>
                    <div class="fw-semibold">{{ k.hoTen }}</div>
                    <small class="text-muted">{{ k.ma }}</small>
                  </td>
                  <td>
                    <div>{{ k.sdt || '—' }}</div>
                    <small class="text-muted">{{ k.email || 'Chưa có email' }}</small>
                  </td>
                  <td class="text-center">{{ k.soDon }}</td>
                  <td class="ad-nowrap">{{ formatMoney(k.chiTieu) }}</td>
                  <td class="ad-nowrap">{{ formatNgayGio(k.muaCuoi) }}</td>
                  <td class="text-center ad-nowrap">{{ k.soNgay }} ngày</td>
                </tr>
                <tr v-if="!items.length"><td colspan="6"><div class="ad-empty">Không có khách nào khớp bộ lọc.</div></td></tr>
              </tbody>
            </table>
          </div>
        </div>
        <BasePagination v-if="total > pageSize" v-model:page="page" :page-size="pageSize" :total="total" />
        <p class="ad-hint mt-3 mb-0">
          Chỉ tính khách đang hoạt động và từng có đơn Hoàn thành. Khách đang có đơn chờ xử lý hoặc đang giao thì không nằm trong danh sách. Tổng chi tiêu không gồm phí vận chuyển.
        </p>
      </template>
    </section>
  </div>
</template>
