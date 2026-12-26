<script setup>
// Mỗi biến thể còn bao nhiêu ở từng chi nhánh. Nhân viên xem được để chỉ khách sang chi nhánh còn hàng.
import { computed, onMounted, reactive, ref, watch } from 'vue'
import api from '../../services/api'
import FilterCard from '../common/FilterCard.vue'
import Select2 from '../common/Select2.vue'
import BasePagination from '../common/BasePagination.vue'
import { usePagination } from '../../composables/usePagination'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { exportExcel } from '../../utils/exportExcel'
import { todayIso } from '../../utils/format'
import { includesText } from '../../utils/text'

const kq = ref({ chiNhanh: [], ds: [] })
const dangTai = ref(true)
const loiTai = ref('')
const loc = reactive({ tuKhoa: '', idHet: '' })

async function tai() {
  try {
    kq.value = (await api.get('/chi-nhanh/ton-kho')).data
    loiTai.value = ''
  } catch (e) {
    loiTai.value = e.message || 'Không tải được tồn kho.'
  } finally {
    dangTai.value = false
  }
}
onMounted(tai)
useAutoRefresh(tai, 3000, { chuDe: ['ton-kho', 'hoa-don', 'san-pham'] })

const dsHet = computed(() => [{ value: '', label: 'Tất cả' }, ...kq.value.chiNhanh.map((c) => ({ value: c.id, label: `Hết ở ${c.ten}` }))])
const ds = computed(() =>
  kq.value.ds.filter((s) => (!loc.idHet || s.ton[loc.idHet] === 0) && (!loc.tuKhoa || includesText(`${s.ma} ${s.tenSanPham} ${s.phanLoai}`, loc.tuKhoa))),
)
const { page, pageSize, total, items } = usePagination(ds, 10)
watch(() => [loc.tuKhoa, loc.idHet], () => (page.value = 1))
const cong = (id) => ds.value.reduce((s, x) => s + (x.ton[id] || 0), 0)

function xuat() {
  exportExcel({
    filename: `ton-kho-chi-nhanh_${todayIso()}.xlsx`,
    sheetName: 'Tồn kho chi nhánh',
    columns: [
      { header: 'Mã biến thể', key: 'ma', width: 18 },
      { header: 'Sản phẩm', key: 'tenSanPham', width: 38 },
      { header: 'Phân loại', key: 'phanLoai', width: 26 },
      ...kq.value.chiNhanh.map((c) => ({ header: c.ten, key: `cn${c.id}`, width: 18 })),
      { header: 'Đang chuyển', key: 'dangChuyen', width: 14 },
      { header: 'Tổng bán được', key: 'tong', width: 14 },
    ],
    rows: ds.value.map((s) => ({ ...s, ...Object.fromEntries(kq.value.chiNhanh.map((c) => [`cn${c.id}`, s.ton[c.id]])) })),
  })
}
</script>

<template>
  <div class="ad-page">
    <FilterCard>
      <div class="ad-filter-grid">
        <div>
          <label class="ad-label" for="tkcn-tim">Tìm kiếm</label>
          <div class="ad-affix">
            <i class="bi bi-search" aria-hidden="true"></i>
            <input id="tkcn-tim" v-model.trim="loc.tuKhoa" type="text" class="form-control ad-control" placeholder="Mã, tên sản phẩm, màu, trọng lượng" autocomplete="off" />
          </div>
        </div>
        <div>
          <label class="ad-label" for="tkcn-het">Tình trạng</label>
          <Select2 id="tkcn-het" v-model="loc.idHet" :options="dsHet" class="ad-control" />
        </div>
      </div>
      <template #actions>
        <button type="button" class="ad-btn" :disabled="!ds.length" @click="xuat"><i class="bi bi-file-earmark-excel" aria-hidden="true"></i> Xuất Excel</button>
      </template>
    </FilterCard>
    <section class="ad-card">
      <h2 class="ad-card-title">Tồn kho chi nhánh</h2>
      <div v-if="dangTai" class="ad-empty">Đang tải dữ liệu…</div>
      <div v-else-if="loiTai" class="ad-empty">{{ loiTai }}</div>
      <template v-else>
        <div class="ad-table-wrap mt-3">
          <div class="ad-table-scroll">
            <table class="ad-table" data-testid="tkcn-bang">
              <thead>
                <tr>
                  <th>Sản phẩm</th>
                  <th v-for="c in kq.chiNhanh" :key="c.id" class="text-center">{{ c.ten }}<br /><small class="text-muted">{{ cong(c.id) }} cái</small></th>
                  <th class="text-center">Đang chuyển</th>
                  <th class="text-center">Tổng bán được</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="s in items" :key="s.id" :data-ma="s.ma">
                  <td class="ad-cell-wrap">
                    <div class="fw-semibold">{{ s.tenSanPham }}</div>
                    <small class="text-muted">{{ s.ma }} · {{ s.phanLoai }}{{ s.dangBan ? '' : ' · ngừng bán' }}</small>
                  </td>
                  <td v-for="c in kq.chiNhanh" :key="c.id" class="text-center" :class="{ 'text-danger fw-semibold': !s.ton[c.id] }">{{ s.ton[c.id] || 'Hết' }}</td>
                  <td class="text-center">{{ s.dangChuyen || '—' }}</td>
                  <td class="text-center fw-bold">{{ s.tong }}</td>
                </tr>
                <tr v-if="!items.length"><td :colspan="kq.chiNhanh.length + 3"><div class="ad-empty">Không có sản phẩm nào khớp bộ lọc.</div></td></tr>
              </tbody>
            </table>
          </div>
        </div>
        <BasePagination v-if="total > pageSize" v-model:page="page" :page-size="pageSize" :total="total" />
        <p class="ad-hint mt-3 mb-0">Nhập hàng ở màn Biến thể sản phẩm là nhập vào chi nhánh chính. Muốn đưa sang chi nhánh khác thì lập phiếu chuyển hàng. Hàng đang chuyển chưa bán được ở đâu.</p>
      </template>
    </section>
  </div>
</template>
