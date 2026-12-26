<script setup>
// Hiệu quả phiếu giảm giá (chỉ Quản lý, backend HieuQuaPhieuService): mỗi phiếu có bao nhiêu đơn Hoàn thành, thu và giảm bao nhiêu.
import { computed, onMounted, reactive, ref, watch } from 'vue'
import api from '../../services/api'
import FilterCard from '../common/FilterCard.vue'
import Select2 from '../common/Select2.vue'
import BasePagination from '../common/BasePagination.vue'
import { usePagination } from '../../composables/usePagination'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { exportExcel } from '../../utils/exportExcel'
import { formatMoney, todayIso } from '../../utils/format'
import { includesText } from '../../utils/text'

const DS_KHOANG = [{ value: '', label: 'Từ trước tới nay' }, ...[30, 90, 180, 365].map((n) => ({ value: n, label: `${n} ngày gần nhất` }))]
const DS_DUNG = [{ value: '', label: 'Tất cả phiếu' }, { value: 'CO', label: 'Đã có đơn dùng' }, { value: 'CHUA', label: 'Chưa có đơn nào' }]

const loc = reactive({ soNgay: '', dung: '', tuKhoa: '' })
const kq = ref({ ds: [], coPhieu: {}, khongPhieu: {} })
const dangTai = ref(true)
const loiTai = ref('')
let lan = 0

async function tai() {
  const nay = ++lan
  try {
    const d = (await api.get('/thong-ke/hieu-qua-phieu', { params: loc.soNgay ? { soNgay: loc.soNgay } : {} })).data
    if (nay !== lan) return
    kq.value = d
    loiTai.value = ''
  } catch (e) {
    if (nay === lan) loiTai.value = e.message || 'Không tải được hiệu quả phiếu giảm giá.'
  } finally {
    if (nay === lan) dangTai.value = false
  }
}
onMounted(tai)
watch(() => loc.soNgay, tai)
useAutoRefresh(tai, 3000, { chuDe: ['hoa-don', 'phieu-giam-gia'] })

const ds = computed(() =>
  kq.value.ds.filter((p) => (!loc.dung || (loc.dung === 'CO') === p.soDon > 0) && (!loc.tuKhoa || includesText(`${p.ma} ${p.ten}`, loc.tuKhoa))),
)
const { page, pageSize, total, items } = usePagination(ds, 10)
watch(() => [loc.dung, loc.tuKhoa], () => (page.value = 1))

const tongDon = computed(() => (kq.value.coPhieu.soDon || 0) + (kq.value.khongPhieu.soDon || 0))
const phanTram = (a, b) => (b > 0 ? `${(Math.round((a / b) * 1000) / 10).toLocaleString('vi-VN')}%` : '—')
// Giảm bao nhiêu trên giá trước khi trừ phiếu
const mucGiam = (p) => phanTram(p.daGiam, p.doanhThu + p.daGiam)

function xuat() {
  exportExcel({
    filename: `hieu-qua-phieu-giam-gia_${todayIso()}.xlsx`,
    sheetName: 'Hiệu quả phiếu',
    columns: [
      { header: 'Mã phiếu', key: 'ma', width: 18 },
      { header: 'Tên phiếu', key: 'ten', width: 34 },
      { header: 'Hình thức', key: 'hinhThuc', width: 12 },
      { header: 'Số lượng phát', key: 'soLuong', width: 14 },
      { header: 'Đơn hoàn thành', key: 'soDon', width: 16 },
      { header: 'Số khách', key: 'soKhach', width: 10 },
      { header: 'Doanh thu', key: 'doanhThu', width: 16, money: true },
      { header: 'Đã giảm', key: 'daGiam', width: 16, money: true },
      { header: 'Đơn trung bình', key: 'donTrungBinh', width: 16, money: true },
    ],
    rows: ds.value.map((p) => ({ ...p, hinhThuc: p.caNhan ? 'Cá nhân' : 'Công khai' })),
  })
}
</script>

<template>
  <div class="ad-page">
    <FilterCard>
      <div class="ad-filter-grid">
        <div>
          <label class="ad-label" for="hqp-tim">Tìm kiếm</label>
          <div class="ad-affix">
            <i class="bi bi-search" aria-hidden="true"></i>
            <input id="hqp-tim" v-model.trim="loc.tuKhoa" type="text" class="form-control ad-control" placeholder="Mã hoặc tên phiếu" autocomplete="off" />
          </div>
        </div>
        <div>
          <label class="ad-label" for="hqp-khoang">Đơn tạo trong</label>
          <Select2 id="hqp-khoang" v-model="loc.soNgay" :options="DS_KHOANG" class="ad-control" />
        </div>
        <div>
          <label class="ad-label" for="hqp-dung">Tình trạng dùng</label>
          <Select2 id="hqp-dung" v-model="loc.dung" :options="DS_DUNG" class="ad-control" />
        </div>
      </div>
      <template #actions>
        <button type="button" class="ad-btn" :disabled="!ds.length" data-testid="hqp-xuat" @click="xuat"><i class="bi bi-file-earmark-excel" aria-hidden="true"></i> Xuất Excel</button>
      </template>
    </FilterCard>

    <section class="ad-card">
      <header class="ad-list-head">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-graph-up"></i></span>
          <div>
            <h2 class="ad-card-title">Hiệu quả phiếu giảm giá</h2>
            <p class="ad-card-sub" data-testid="hqp-tong">
              {{ kq.coPhieu.soDon || 0 }} / {{ tongDon }} đơn hoàn thành có dùng phiếu ({{ phanTram(kq.coPhieu.soDon || 0, tongDon) }}), đã giảm tổng {{ formatMoney(kq.coPhieu.daGiam || 0) }}
            </p>
          </div>
        </div>
      </header>

      <div v-if="dangTai" class="ad-empty">Đang tải dữ liệu…</div>
      <div v-else-if="loiTai" class="ad-empty">{{ loiTai }}</div>
      <template v-else>
        <p v-if="kq.coPhieu.soDon && kq.khongPhieu.soDon" class="mt-3 mb-0" data-testid="hqp-so-sanh">
          Đơn dùng phiếu trung bình <b>{{ formatMoney(kq.coPhieu.donTrungBinh) }}</b>, đơn không dùng phiếu trung bình <b>{{ formatMoney(kq.khongPhieu.donTrungBinh) }}</b>.
        </p>
        <div class="ad-table-wrap mt-3">
          <div class="ad-table-scroll">
            <table class="ad-table" data-testid="hqp-bang">
              <thead>
                <tr>
                  <th>Phiếu</th>
                  <th>Hình thức</th>
                  <th class="text-center">Số lượng phát</th>
                  <th class="text-center">Đơn hoàn thành</th>
                  <th class="text-center">Số khách</th>
                  <th>Doanh thu</th>
                  <th>Đã giảm</th>
                  <th>Đơn trung bình</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="p in items" :key="p.id" :data-ma="p.ma">
                  <td>
                    <div class="fw-semibold">{{ p.ma }}</div>
                    <small class="text-muted">{{ p.ten }}</small>
                  </td>
                  <td class="ad-nowrap"><span class="ad-pill" :class="p.caNhan ? 'ad-pill-blue' : 'ad-pill-gray'">{{ p.caNhan ? 'Cá nhân' : 'Công khai' }}</span></td>
                  <td class="text-center">{{ p.soLuong ?? '—' }}</td>
                  <td class="text-center fw-bold">{{ p.soDon || 'Chưa có' }}</td>
                  <td class="text-center">{{ p.soKhach || '—' }}</td>
                  <td class="ad-nowrap">{{ p.soDon ? formatMoney(p.doanhThu) : '—' }}</td>
                  <td class="ad-nowrap">
                    <template v-if="p.soDon">{{ formatMoney(p.daGiam) }} <small class="text-muted">({{ mucGiam(p) }})</small></template>
                    <template v-else>—</template>
                  </td>
                  <td class="ad-nowrap">{{ p.soDon ? formatMoney(p.donTrungBinh) : '—' }}</td>
                </tr>
                <tr v-if="!items.length"><td colspan="8"><div class="ad-empty">Không có phiếu nào khớp bộ lọc.</div></td></tr>
              </tbody>
            </table>
          </div>
        </div>
        <BasePagination v-if="total > pageSize" v-model:page="page" :page-size="pageSize" :total="total" />
        <p class="ad-hint mt-3 mb-0">
          Chỉ tính đơn Hoàn thành; doanh thu đã trừ tiền giảm và không gồm phí vận chuyển. Số khách không đếm khách lẻ.
          Đơn dùng phiếu lớn hơn chưa chắc là nhờ phiếu, vì nhiều phiếu đòi đơn tối thiểu.
        </p>
      </template>
    </section>
  </div>
</template>
