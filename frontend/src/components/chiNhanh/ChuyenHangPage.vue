<script setup>
// Phiếu chuyển hàng giữa các chi nhánh. Quản lý lập / hủy; chi nhánh nhận đếm hàng rồi bấm nhận (nhân viên chỉ nhận phiếu về chi nhánh mình).
import { computed, onMounted, reactive, ref, watch } from 'vue'
import api from '../../services/api'
import FilterCard from '../common/FilterCard.vue'
import Select2 from '../common/Select2.vue'
import BaseModal from '../common/BaseModal.vue'
import BasePagination from '../common/BasePagination.vue'
import LapPhieuChuyenModal from './LapPhieuChuyenModal.vue'
import { usePagination } from '../../composables/usePagination'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { useAuth } from '../../composables/useAuth'
import { useToast } from '../../composables/useToast'
import { chiNhanh } from '../../composables/useChiNhanh'
import { formatNgayGio } from '../../utils/format'
import { includesText } from '../../utils/text'

const TT = { 0: { ten: 'Đã hủy', pill: 'ad-pill-gray' }, 1: { ten: 'Đang chuyển', pill: 'ad-pill-amber' }, 2: { ten: 'Đã nhận', pill: 'ad-pill-green' } }
const DS_TT = [{ value: '', label: 'Tất cả' }, { value: '1', label: 'Đang chuyển' }, { value: '2', label: 'Đã nhận' }, { value: '0', label: 'Đã hủy' }]

const auth = useAuth()
const toast = useToast()
const ds = ref([])
const dangTai = ref(true)
const loiTai = ref('')
const loc = reactive({ tuKhoa: '', trangThai: '' })
const moLap = ref(false)
const xem = ref(null) // phiếu đang mở
const nhap = reactive({ so: {}, ghiChu: '', viec: '' }) // viec: '' xem | 'nhan' | 'huy'
const loi = ref('')
const dangGui = ref(false)

async function tai() {
  try {
    ds.value = (await api.get('/chuyen-hang')).data
    loiTai.value = ''
  } catch (e) {
    loiTai.value = e.message || 'Không tải được phiếu chuyển hàng.'
  } finally {
    dangTai.value = false
  }
}
onMounted(tai)
useAutoRefresh(tai, 3000, { chuDe: ['ton-kho'] })

const loc2 = computed(() =>
  ds.value.filter((p) => (loc.trangThai === '' || String(p.trangThai) === loc.trangThai) && (!loc.tuKhoa || includesText(`${p.ma} ${p.tenGui} ${p.tenNhan} ${p.items.map((x) => `${x.ma} ${x.ten}`).join(' ')}`, loc.tuKhoa))),
)
const { page, pageSize, total, items } = usePagination(loc2, 10)
watch(() => [loc.tuKhoa, loc.trangThai], () => (page.value = 1))
const tong = (p, k = 'soLuong') => p.items.reduce((s, x) => s + (Number(x[k]) || 0), 0)

function mo(p, viec = '') {
  xem.value = p
  loi.value = ''
  Object.assign(nhap, { viec, ghiChu: '', so: Object.fromEntries(p.items.map((x) => [x.idBienThe, x.soLuong])) })
}
const thieu = computed(() => !!xem.value && xem.value.items.some((x) => Number(nhap.so[x.idBienThe]) < x.soLuong))
async function gui() {
  if (dangGui.value) return
  const p = xem.value
  const nhan = nhap.viec === 'nhan'
  loi.value = ''
  if (nhan && p.items.some((x) => !/^\d+$/.test(String(nhap.so[x.idBienThe])) || Number(nhap.so[x.idBienThe]) > x.soLuong)) loi.value = 'Số nhận phải từ 0 đến số đã gửi.'
  else if (!nhap.ghiChu.trim() && (!nhan || thieu.value)) loi.value = nhan ? 'Nhận thiếu so với phiếu gửi, vui lòng ghi lý do.' : 'Vui lòng ghi lý do hủy phiếu.'
  if (loi.value) return
  dangGui.value = true
  try {
    const than = nhan ? { ghiChu: nhap.ghiChu, items: p.items.map((x) => ({ idBienThe: x.idBienThe, soLuong: Number(nhap.so[x.idBienThe]) })) } : { lyDo: nhap.ghiChu }
    ds.value = (await api.post(`/chuyen-hang/${p.id}/${nhap.viec}`, than)).data
    toast.success(nhan ? `Đã nhận hàng của phiếu ${p.ma}.` : `Đã hủy phiếu ${p.ma}, hàng về lại ${p.tenGui}.`)
    xem.value = null
  } catch (e) {
    loi.value = e.message || 'Chưa làm được, vui lòng thử lại.'
    tai()
  } finally {
    dangGui.value = false
  }
}
function lapXong(d) {
  ds.value = d
  moLap.value = false
}
</script>

<template>
  <div class="ad-page">
    <FilterCard>
      <div class="ad-filter-grid">
        <div>
          <label class="ad-label" for="chp-tim">Tìm kiếm</label>
          <div class="ad-affix">
            <i class="bi bi-search" aria-hidden="true"></i>
            <input id="chp-tim" v-model.trim="loc.tuKhoa" type="text" class="form-control ad-control" placeholder="Mã phiếu, chi nhánh, sản phẩm" autocomplete="off" />
          </div>
        </div>
        <div>
          <label class="ad-label" for="chp-tt">Trạng thái</label>
          <Select2 id="chp-tt" v-model="loc.trangThai" :options="DS_TT" class="ad-control" />
        </div>
      </div>
    </FilterCard>
    <section class="ad-card">
      <header class="ad-list-head">
        <h2 class="ad-card-title">Phiếu chuyển hàng</h2>
        <button v-if="auth.laQuanLy.value && chiNhanh.nhieu" type="button" class="ad-btn ad-btn-primary" data-testid="ch-lap" @click="moLap = true"><i class="bi bi-plus-lg" aria-hidden="true"></i> Lập phiếu</button>
      </header>
      <div v-if="dangTai" class="ad-empty">Đang tải dữ liệu…</div>
      <div v-else-if="loiTai" class="ad-empty">{{ loiTai }}</div>
      <template v-else>
        <div class="ad-table-wrap mt-3">
          <div class="ad-table-scroll">
            <table class="ad-table" data-testid="ch-bang">
              <thead><tr><th>Mã phiếu</th><th>Từ</th><th>Sang</th><th class="text-center">Số lượng</th><th>Người lập</th><th>Trạng thái</th><th class="ad-col-actions">Hành động</th></tr></thead>
              <tbody>
                <tr v-for="p in items" :key="p.id" :data-ma="p.ma">
                  <td><span class="ad-code">{{ p.ma }}</span></td>
                  <td class="ad-cell-wrap">{{ p.tenGui }}</td>
                  <td class="ad-cell-wrap">{{ p.tenNhan }}</td>
                  <td class="text-center">{{ p.trangThai === 2 && tong(p, 'soLuongNhan') !== tong(p) ? `${tong(p, 'soLuongNhan')} / ${tong(p)}` : tong(p) }}</td>
                  <td>{{ p.nguoiTao }}<small class="text-muted d-block">{{ formatNgayGio(p.ngayTao) }}</small></td>
                  <td><span class="ad-pill" :class="TT[p.trangThai].pill">{{ TT[p.trangThai].ten }}</span></td>
                  <td class="ad-col-actions">
                    <div class="ad-actions">
                      <button v-if="p.duocNhan" type="button" class="ad-btn ad-btn-sm" @click="mo(p, 'nhan')">Nhận hàng</button>
                      <button v-if="p.duocHuy" type="button" class="ad-btn ad-btn-sm" @click="mo(p, 'huy')">Hủy phiếu</button>
                      <button type="button" class="ad-icon-btn" title="Xem" :aria-label="`Xem phiếu ${p.ma}`" @click="mo(p)"><i class="bi bi-eye" aria-hidden="true"></i></button>
                    </div>
                  </td>
                </tr>
                <tr v-if="!items.length"><td colspan="7"><div class="ad-empty">{{ ds.length ? 'Không có phiếu nào khớp bộ lọc.' : chiNhanh.nhieu ? 'Chưa có phiếu chuyển hàng nào.' : 'Cửa hàng mới có một chi nhánh nên chưa cần chuyển hàng.' }}</div></td></tr>
              </tbody>
            </table>
          </div>
        </div>
        <BasePagination v-if="total > pageSize" v-model:page="page" :page-size="pageSize" :total="total" />
      </template>
    </section>

    <LapPhieuChuyenModal v-if="moLap" @close="moLap = false" @xong="lapXong" />

    <BaseModal v-if="xem" :title="`${nhap.viec === 'nhan' ? 'Nhận hàng' : nhap.viec === 'huy' ? 'Hủy phiếu' : 'Phiếu'} ${xem.ma}`" size="lg" :static-backdrop="!!nhap.viec" @close="xem = null">
      <p class="mb-2">{{ xem.tenGui }} <i class="bi bi-arrow-right" aria-hidden="true"></i> <b>{{ xem.tenNhan }}</b> · {{ TT[xem.trangThai].ten }}</p>
      <p v-if="xem.ghiChu" class="mb-2">Ghi chú: {{ xem.ghiChu }}</p>
      <p v-if="xem.nguoiKetThuc" class="mb-2">{{ xem.trangThai === 2 ? 'Người nhận' : 'Người hủy' }}: {{ xem.nguoiKetThuc }}, {{ formatNgayGio(xem.ngayKetThuc) }}<template v-if="xem.ghiChuKetThuc">. {{ xem.ghiChuKetThuc }}</template></p>
      <table class="ad-table" data-testid="ch-chi-tiet">
        <thead><tr><th>Sản phẩm</th><th class="text-center">Số gửi</th><th v-if="nhap.viec === 'nhan' || xem.trangThai === 2" class="text-center" style="width: 140px">Số nhận</th></tr></thead>
        <tbody>
          <tr v-for="x in xem.items" :key="x.idBienThe">
            <td class="ad-cell-wrap">{{ x.ten }} <small class="text-muted">{{ x.ma }}</small></td>
            <td class="text-center">{{ x.soLuong }}</td>
            <td v-if="nhap.viec === 'nhan'"><input v-model="nhap.so[x.idBienThe]" type="number" min="0" :max="x.soLuong" class="form-control ad-control" :aria-label="`Số nhận ${x.ma}`" /></td>
            <td v-else-if="xem.trangThai === 2" class="text-center" :class="{ 'text-danger fw-bold': x.soLuongNhan < x.soLuong }">{{ x.soLuongNhan }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="nhap.viec" class="mt-3">
        <label class="ad-label" for="chp-ghi-chu">{{ nhap.viec === 'huy' ? 'Lý do hủy' : thieu ? 'Lý do nhận thiếu' : 'Ghi chú' }} <span v-if="nhap.viec === 'huy' || thieu" class="text-danger">*</span></label>
        <input id="chp-ghi-chu" v-model="nhap.ghiChu" type="text" class="form-control ad-control" maxlength="255" />
        <p v-if="thieu" class="ad-hint mt-1 mb-0">Phần thiếu không vào kho nào; phiếu lưu lại cả số gửi và số nhận.</p>
      </div>
      <p v-if="loi" class="text-danger mt-3 mb-0" role="alert">{{ loi }}</p>
      <template v-if="nhap.viec" #footer>
        <button type="button" class="ad-btn" @click="xem = null">Đóng</button>
        <button type="button" class="ad-btn ad-btn-primary" data-testid="ch-xac-nhan" :disabled="dangGui" @click="gui">{{ nhap.viec === 'nhan' ? 'Xác nhận đã nhận' : 'Hủy phiếu' }}</button>
      </template>
    </BaseModal>
  </div>
</template>
