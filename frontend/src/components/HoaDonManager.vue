<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import api from '../services/api'
import FilterCard from './common/FilterCard.vue'
import BasePagination from './common/BasePagination.vue'
import { useToast } from '../composables/useToast'
import { useAutoRefresh } from '../composables/useAutoRefresh'
import { formatMoney, todayIso } from '../utils/format'
import { exportExcel } from '../utils/exportExcel'
import DateInput from './common/DateInput.vue'
import { TAB_TRANG_THAI, trangThaiOf } from '../constants/hoaDon'
import HoaDonScannerModal from './hoaDon/HoaDonScannerModal.vue'
import { chiNhanh } from '../composables/useChiNhanh'

/** Màu nhãn Thanh toán: đủ = xanh lá, một phần = vàng, đã hoàn tiền = tím, chưa = xám. */
const MAU_THANH_TOAN = { 'Đã thanh toán': 'ad-pill-green', 'Thanh toán một phần': 'ad-pill-amber', 'Đã hoàn tiền': 'ad-pill-purple' }
const pillThanhToan = (t) => MAU_THANH_TOAN[t] || 'ad-pill-gray'

const router = useRouter()
const toast = useToast()
const showScannerModal = ref(false)
const moQuetMa = () => { showScannerModal.value = true }
/* ----- Loại đơn: gộp chung 1 danh sách hóa đơn, lọc theo loại đơn khi cần ----- */
const dsLoaiDon = [
  { value: '', label: 'Tất cả loại đơn' },
  { value: 'TAI_QUAY', label: 'Tại quầy' },
  { value: 'ONLINE', label: 'Trực tuyến' },
]

/* ----- Trạng thái hóa đơn: nhãn + màu nhãn dùng chung với trang chi tiết (constants/hoaDon.js) ----- */
const TABS = TAB_TRANG_THAI

/* ----- Bộ lọc: đổi là tự lọc, không cần bấm Tìm kiếm ----- */
// Từ ngày / Đến ngày mặc định là NGÀY HIỆN TẠI (theo giờ máy): mở trang thấy ngay hóa đơn hôm nay;
// "Đặt lại bộ lọc" cũng đưa về hôm nay. Muốn xem mọi ngày thì xóa trống hai ô ngày.
// Ngày hiện tại được cập nhật liên tục: để trang mở qua 0h (hoặc máy ngủ rồi mở lại) thì ô nào đang
// là "hôm nay" tự nhảy sang ngày mới và danh sách tải lại; ô người dùng đã tự chọn ngày khác thì giữ nguyên.
const defaultFilters = () => {
  const homNay = todayIso()
  return { maHoaDon: '', tuNgay: homNay, denNgay: homNay, loaiDon: '', idChiNhanh: '' }
}
const filters = reactive(defaultFilters())
let homNayDangDung = filters.tuNgay
const KIEM_TRA_NGAY_MS = 30 * 1000

/** Qua ngày mới thì đưa các ô đang là "hôm nay" sang ngày mới. Trả về true nếu bộ lọc có đổi (watch sẽ tự tải lại). */
function capNhatNgayHienTai() {
  const moi = todayIso()
  if (moi === homNayDangDung) return false
  const cu = homNayDangDung
  homNayDangDung = moi
  let doi = false
  if (filters.tuNgay === cu) { filters.tuNgay = moi; doi = true }
  if (filters.denNgay === cu) { filters.denNgay = moi; doi = true }
  return doi
}
const activeTab = ref(null)

const list = ref([])
const dem = ref({}) // số hóa đơn theo từng tab: { tatCa, 0..6 } (áp cùng bộ lọc, trừ tab trạng thái)
const loading = ref(false)
const page = ref(1)
const pageSize = ref(5)
const total = ref(0)

function buildParams(pageIndex, size) {
  return {
    page: pageIndex,
    size,
    maHoaDon: filters.maHoaDon.trim() || null,
    tuNgay: filters.tuNgay || null,
    denNgay: filters.denNgay || null,
    kenh: filters.loaiDon || null,
    trangThai: activeTab.value,
    ...(filters.idChiNhanh ? { idChiNhanh: filters.idChiNhanh } : {}),
  }
}

// Số hóa đơn hiện trên từng tab (lỗi thì giữ số cũ, không làm hỏng trang)
let demSeq = 0
async function loadDem() {
  const seq = ++demSeq
  try {
    const { data } = await api.get('/hoa-don/dem-trang-thai', {
      params: {
        maHoaDon: filters.maHoaDon.trim() || null,
        tuNgay: filters.tuNgay || null,
        denNgay: filters.denNgay || null,
        kenh: filters.loaiDon || null,
        ...(filters.idChiNhanh ? { idChiNhanh: filters.idChiNhanh } : {}),
      },
    })
    if (seq === demSeq) dem.value = data || {}
  } catch {
    // bỏ qua
  }
}
const demCua = (tab) => dem.value[tab.value === null ? 'tatCa' : String(tab.value)] ?? 0
// Menu trạng thái chỉ hiện trạng thái có đơn ở tab kênh đang xem (vd tab tại quầy không có "Chờ xác nhận" của đơn online)
const tabsHien = computed(() => TABS.filter((t) => t.value === null || t.value === activeTab.value || demCua(t) > 0))

/* ----- Dropdown Trạng thái (#statusDropdown) ----- */
const isStatusOpen = ref(false)
const statusDropdownRef = ref(null)

const nhanTrangThaiDangChon = computed(() => {
  const t = TABS.find((tab) => tab.value === activeTab.value) ?? TABS[0]
  return `${t.label} (${demCua(t)})`
})

function chonTrangThai(val) {
  activeTab.value = val
  isStatusOpen.value = false
}

function onOutsideStatusDropdown(e) {
  if (statusDropdownRef.value && !statusDropdownRef.value.contains(e.target)) {
    isStatusOpen.value = false
  }
}

// loadSeq: lần tải cũ về chậm không được ghi đè kết quả của lần tải mới hơn
let loadSeq = 0
async function load(quiet = false) {
  const seq = ++loadSeq
  if (!quiet) loading.value = true
  loadDem()
  try {
    const { data } = await api.get('/hoa-don', { params: buildParams(page.value - 1, pageSize.value) })
    if (seq !== loadSeq) return
    list.value = data.content
    total.value = data.totalElements
    // Đang ở trang không còn dữ liệu (vd lọc ra ít hơn) thì lùi về trang cuối có dữ liệu
    const trangCuoi = Math.max(1, Math.ceil(data.totalElements / pageSize.value))
    if (page.value > trangCuoi) page.value = trangCuoi
  } catch (e) {
    // Lỗi bộ lọc (vd Từ ngày sau Đến ngày khi gõ tay) thì hiện đúng lý do backend trả về
    if (seq === loadSeq && !quiet) toast.error(e?.response?.data?.message || 'Không tải được danh sách hóa đơn. Vui lòng thử lại.')
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

// Đổi bộ lọc / tab: về trang 1 rồi tải lại. Ô mã hóa đơn chờ 300ms sau khi ngừng gõ.
let timer = null
watch(
  () => [filters.maHoaDon, filters.tuNgay, filters.denNgay, filters.loaiDon, activeTab.value, filters.idChiNhanh],
  (moi, cu) => {
    clearTimeout(timer)
    const chiDoiMa = moi[0] !== cu[0] && moi.slice(1).every((v, i) => v === cu[i + 1])
    const chay = () => {
      if (page.value !== 1) page.value = 1 // đổi trang sẽ tự tải lại
      else load()
    }
    if (chiDoiMa) timer = setTimeout(chay, 300)
    else chay()
  },
)
watch([page, pageSize], () => load())
const onDonMoi = () => {
  if (!capNhatNgayHienTai()) load(true)
}
let dongHoNgay = null
onBeforeUnmount(() => {
  clearTimeout(timer)
  clearInterval(dongHoNgay)
  document.removeEventListener('mousedown', onOutsideStatusDropdown)
  window.removeEventListener('footstyle:don-moi', onDonMoi)
})
onMounted(() => {
  load()
  dongHoNgay = setInterval(capNhatNgayHienTai, KIEM_TRA_NGAY_MS)
  document.addEventListener('mousedown', onOutsideStatusDropdown)
  window.addEventListener('footstyle:don-moi', onDonMoi)
})
// Quay lại tab: kiểm tra ngày trước (đổi ngày thì watch tải lại), không đổi thì tải lại lặng lẽ như cũ
// Có tin thay đổi hóa đơn thì tải ngầm ngay (đơn online mới, đơn vừa đổi trạng thái hiện ra không cần F5), kèm hỏi lại định kỳ để phòng sót (xem useAutoRefresh); giữ trang / bộ lọc / tab đang xem
useAutoRefresh(() => (capNhatNgayHienTai() ? undefined : load(true)), 1500, {
  chuKyMs: 15_000,
  chuKyDuPhongMs: 60_000,
  chuDe: ['hoa-don'],
})

const resetFilters = () => {
  Object.assign(filters, defaultFilters())
  homNayDangDung = filters.tuNgay
  activeTab.value = null
}

const xemChiTiet = (id) => router.push(`/hoa-don/${id}`)

/* ----- Hiển thị ----- */
const formatNgay = (v) => {
  if (!v) return ''
  const d = new Date(v)
  return `${d.getDate()}/${d.getMonth() + 1}/${d.getFullYear()}`
}
const tenKhach = (hd) => hd.tenKhachHang || 'Khách vãng lai'

/* ----- Xuất Excel: toàn bộ hóa đơn khớp bộ lọc hiện tại (không chỉ trang đang xem) ----- */
const exporting = ref(false)
async function exportFile() {
  if (!total.value) {
    toast.error('Không có hóa đơn nào để xuất.')
    return
  }
  exporting.value = true
  try {
    const rows = []
    const size = 100 // backend cho tối đa 100 dòng mỗi lần
    const soTrang = Math.ceil(total.value / size)
    for (let p = 0; p < soTrang; p++) {
      const { data } = await api.get('/hoa-don', { params: buildParams(p, size) })
      rows.push(...data.content)
    }
    exportExcel({
      filename: `hoa_don_${todayIso()}.xlsx`,
      sheetName: 'Hóa đơn',
      columns: [
        { header: 'STT', key: 'stt', width: 6 },
        { header: 'Mã HD', key: 'ma', width: 14 },
        { header: 'Mã NV', key: 'maNv', width: 12 },
        { header: 'Tên KH', key: 'tenKh', width: 24 },
        { header: 'SĐT KH', key: 'sdt', width: 14 },
        { header: 'Tổng tiền TT (₫)', key: 'tien', width: 18, money: true },
        { header: 'Hình thức mua', key: 'loai', width: 16 },
        { header: 'Phương thức thanh toán', key: 'pttt', width: 26 },
        { header: 'Ngày tạo', key: 'ngay', width: 12 },
        { header: 'Trạng thái', key: 'trangThai', width: 16 },
        { header: 'Thanh toán', key: 'thanhToan', width: 20 },
        ...(chiNhanh.nhieu ? [{ header: 'Chi nhánh', key: 'chiNhanh', width: 24 }] : []),
      ],
      rows: rows.map((hd, i) => ({
        stt: i + 1,
        ma: hd.maHoaDon,
        maNv: hd.maNhanVien || '',
        tenKh: tenKhach(hd),
        sdt: hd.sdtKhachHang || '',
        tien: Number(hd.tongTien) || 0, // để dạng SỐ để Excel cộng / lọc được
        loai: hd.hinhThucMua || (hd.loaiDon === 'Trực tuyến' ? 'Trực tuyến' : 'Mua tại quầy'),
        pttt: hd.hinhThucThanhToan || '', // góp ý 25/11: ghi giống chi tiết hóa đơn (Chuyển khoản VietQR / Chuyển khoản ngân hàng...)
        ngay: formatNgay(hd.ngayTao),
        trangThai: trangThaiOf(hd.trangThai).label,
        thanhToan: hd.trangThaiThanhToan || '',
        chiNhanh: hd.tenChiNhanh || '',
      })),
    })
    toast.success(`Đã xuất ${rows.length} hóa đơn ra file Excel.`)
  } catch {
    toast.error('Không thể xuất file. Vui lòng thử lại.')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="ad-page">
    <FilterCard title="Bộ lọc">
      <div class="ad-filter-grid ad-filter-grid--hd">
        <div>
          <label class="ad-label" for="hd-ma">Mã hóa đơn</label>
          <div class="ad-affix">
            <input
              id="hd-ma"
              v-model="filters.maHoaDon"
              type="text"
              class="form-control ad-control has-btn"
              placeholder="Nhập hoặc bấm nút quét mã..."
              autocomplete="off"
            />
            <button
              type="button"
              class="ad-affix-btn"
              title="Quét mã hóa đơn"
              aria-label="Quét mã hóa đơn"
              @click="moQuetMa"
            >
              <i class="bi bi-qr-code-scan" aria-hidden="true"></i>
            </button>
          </div>
        </div>
        <div>
          <label class="ad-label" for="hd-tu-ngay">Từ ngày</label>
          <DateInput id="hd-tu-ngay" v-model="filters.tuNgay" class="form-control ad-control" :max="filters.denNgay || undefined" />
        </div>
        <div>
          <label class="ad-label" for="hd-den-ngay">Đến ngày</label>
          <DateInput id="hd-den-ngay" v-model="filters.denNgay" class="form-control ad-control" :min="filters.tuNgay || undefined" />
        </div>
        <div>
          <label class="ad-label" for="hd-loai">Loại đơn</label>
          <select id="hd-loai" v-model="filters.loaiDon" class="form-select ad-control">
            <option v-for="opt in dsLoaiDon" :key="opt.value" :value="opt.value">{{ opt.label }}</option>
          </select>
        </div>
        <div v-if="chiNhanh.nhieu">
          <label class="ad-label" for="hd-chi-nhanh">Chi nhánh</label>
          <select id="hd-chi-nhanh" v-model="filters.idChiNhanh" class="form-select ad-control">
            <option value="">Tất cả chi nhánh</option>
            <option v-for="c in chiNhanh.ds" :key="c.id" :value="c.id">{{ c.ten }}</option>
          </select>
        </div>
        <div>
          <label class="ad-label" for="statusDropdown">Trạng thái</label>
          <div class="st-select" id="statusDropdown" ref="statusDropdownRef" :class="{ open: isStatusOpen }">
            <button
              type="button"
              class="st-select__toggle"
              :aria-expanded="isStatusOpen"
              @click.stop="isStatusOpen = !isStatusOpen"
            >
              <span class="st-select__label">{{ nhanTrangThaiDangChon }}</span>
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <path d="M6 9l6 6 6-6"/>
              </svg>
            </button>

            <ul class="st-select__menu">
              <li
                v-for="t in tabsHien"
                :key="String(t.value)"
                :class="{ active: activeTab === t.value }"
                @click="chonTrangThai(t.value)"
              >
                <span>{{ t.label }} ({{ demCua(t) ?? 0 }})</span>
                <svg
                  v-if="activeTab === t.value"
                  class="check"
                  width="16"
                  height="16"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2.5"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                >
                  <path d="M5 12l5 5L20 7"/>
                </svg>
              </li>
            </ul>

            <select id="hd-trang-thai" v-model="activeTab" class="d-none" aria-hidden="true" tabindex="-1">
              <option v-for="t in TABS" :key="String(t.value)" :value="t.value">
                {{ t.label }} ({{ demCua(t) ?? 0 }})
              </option>
            </select>
          </div>
        </div>
        <div class="ad-filter-reset">
          <button type="button" class="ad-btn" @click="resetFilters">
            <i class="bi bi-arrow-counterclockwise" aria-hidden="true"></i> Đặt lại bộ lọc
          </button>
        </div>
      </div>
    </FilterCard>

    <section class="ad-card">
      <header class="ad-list-head">
        <h2 class="ad-card-title">Danh sách hóa đơn</h2>
        <div class="d-flex align-items-center gap-2">
          <button type="button" class="ad-btn" @click="moQuetMa">
            <i class="bi bi-qr-code-scan" aria-hidden="true"></i> Quét mã hóa đơn
          </button>
          <button type="button" class="ad-btn ad-btn-primary" :disabled="exporting" @click="exportFile">
            <span v-if="exporting" class="spinner-border spinner-border-sm" aria-hidden="true"></span>
            <i v-else class="bi bi-box-arrow-up" aria-hidden="true"></i>
            Xuất Excel
          </button>
        </div>
      </header>

      <div class="ad-table-wrap">
        <div class="ad-table-scroll">
          <table class="ad-table">
            <thead>
              <tr>
                <th class="ad-col-stt">STT</th>
                <th>Mã HD</th>
                <th>Mã NV</th>
                <th>Tên KH</th>
                <th>SĐT KH</th>
                <th>Tổng tiền TT</th>
                <th>Hình thức mua</th>
                <th v-if="chiNhanh.nhieu">Chi nhánh</th>
                <th>Ngày tạo</th>
                <th>Trạng thái</th>
                <th>Thanh toán</th>
                <th class="ad-col-actions">Hành động</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="loading">
                <td :colspan="chiNhanh.nhieu ? 12 : 11">
                  <div class="ad-empty">
                    <span class="spinner-border spinner-border-sm" aria-hidden="true"></span> Đang tải dữ liệu...
                  </div>
                </td>
              </tr>
              <tr v-else-if="!list.length">
                <td :colspan="chiNhanh.nhieu ? 12 : 11">
                  <div class="ad-empty">Không tìm thấy hóa đơn nào phù hợp với điều kiện lọc.</div>
                </td>
              </tr>
              <template v-else>
                <tr v-for="(hd, i) in list" :key="hd.id">
                  <td class="ad-col-stt">{{ (page - 1) * pageSize + i + 1 }}</td>
                  <td><span class="ad-code ad-nowrap">{{ hd.maHoaDon }}</span></td>
                  <td class="ad-nowrap">{{ hd.maNhanVien || '—' }}</td>
                  <td class="ad-cell-wrap">{{ tenKhach(hd) }}</td>
                  <td class="ad-nowrap">{{ hd.sdtKhachHang || '—' }}</td>
                  <td class="ad-nowrap hd-money">{{ formatMoney(hd.tongTien) }}</td>
                  <td class="ad-nowrap" data-testid="hd-hinh-thuc">
                    <span class="hd-hinh-thuc" :class="{ 'is-giao': hd.hinhThucMua === 'Giao tận nơi' || hd.loaiDon === 'Trực tuyến' }">
                      <i class="bi" :class="hd.hinhThucMua === 'Giao tận nơi' || hd.loaiDon === 'Trực tuyến' ? 'bi-truck' : 'bi-shop'" aria-hidden="true"></i> {{ hd.hinhThucMua || (hd.loaiDon === 'Trực tuyến' ? 'Trực tuyến' : 'Mua tại quầy') }}
                    </span>
                  </td>
                  <td v-if="chiNhanh.nhieu" class="ad-cell-wrap" data-testid="hd-ten-chi-nhanh">{{ hd.tenChiNhanh || '—' }}</td>
                  <td class="ad-nowrap">{{ formatNgay(hd.ngayTao) }}</td>
                  <td>
                    <span class="ad-pill" :class="trangThaiOf(hd.trangThai).pill">{{ trangThaiOf(hd.trangThai).label }}</span>
                  </td>
                  <!-- Hội đồng 12/12: trạng thái thanh toán tự cập nhật (khách trả tiền xong thì danh sách tự tải lại) -->
                  <td class="ad-nowrap" data-testid="hd-thanh-toan">
                    <span v-if="hd.trangThaiThanhToan" class="ad-pill" :class="pillThanhToan(hd.trangThaiThanhToan)">{{ hd.trangThaiThanhToan }}</span>
                  </td>
                  <td class="ad-col-actions">
                    <div class="ad-actions">
                      <button
                        type="button"
                        class="ad-icon-btn"
                        title="Xem chi tiết"
                        :aria-label="`Xem chi tiết hóa đơn ${hd.maHoaDon}`"
                        @click="xemChiTiet(hd.id)"
                      >
                        <i class="bi bi-eye" aria-hidden="true"></i>
                      </button>
                    </div>
                  </td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>
      </div>

      <BasePagination v-if="total" v-model:page="page" :page-size="pageSize" :total="total" />
    </section>

    <!-- Hộp thoại quét mã hóa đơn -->
    <HoaDonScannerModal
      v-if="showScannerModal"
      @close="showScannerModal = false"
    />
  </div>
</template>

<style scoped>
.hd-hinh-thuc {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 10px;
  font-size: 0.82rem;
  font-weight: 600;
  color: #334155;
  background: #f1f5f9;
  border-radius: 999px;
}
.hd-hinh-thuc.is-giao {
  color: #1d4ed8;
  background: #eff6ff;
}

.hd-money {
  color: #c62836;
  font-weight: 700;
}

.st-select {
  position: relative;
  width: 100%;
}

.st-select__toggle {
  width: 100%;
  min-height: 42px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  background: #fff;
  color: #111827;
  border: 1.5px solid #d0d5dd;
  border-radius: 12px;
  font-size: 15px;
  text-align: left;
  cursor: pointer;
  transition: border-color .2s, box-shadow .2s;
}

.st-select__toggle:hover,
.st-select.open .st-select__toggle {
  border-color: #2563eb;
}

.st-select.open .st-select__toggle {
  box-shadow: 0 0 0 3px rgba(37, 99, 235, .15);
}

.st-select__toggle svg {
  flex-shrink: 0;
  transition: transform .2s;
}
.st-select.open .st-select__toggle svg {
  transform: rotate(180deg);
}

.st-select__menu {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  right: 0;
  z-index: 1000;
  margin: 0;
  padding: 6px;
  list-style: none;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 14px;
  box-shadow: 0 10px 30px rgba(0, 0, 0, .12);
  max-height: 320px;
  overflow-y: auto;

  opacity: 0;
  visibility: hidden;
  transform: translateY(-6px);
  transition: all .15s ease;
}

.st-select.open .st-select__menu {
  opacity: 1;
  visibility: visible;
  transform: translateY(0);
}

.st-select__menu li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 14px;
  color: #374151;
  cursor: pointer;
  transition: background .15s, color .15s;
}

.st-select__menu li:hover {
  background: #f3f4f6;
}

.st-select__menu li.active,
.st-select__menu li.active:hover {
  background: #e8f0fe;
  color: #1d6fe8;
  font-weight: 600;
}

.st-select__menu li .check {
  flex-shrink: 0;
  margin-left: 8px;
}
</style>

<style>
/* Đồng bộ thanh cuộn mảnh, tiệp màu sáng cho toàn bộ web và menu bên trái */
:root,
* {
  color-scheme: light;
  scrollbar-width: thin;
  scrollbar-color: #e2e8f0 transparent;
}

*::-webkit-scrollbar {
  width: 6px;
  height: 6px;
}

*::-webkit-scrollbar-track {
  background: transparent;
}

*::-webkit-scrollbar-thumb {
  background-color: #e2e8f0;
  border-radius: 999px;
}

*::-webkit-scrollbar-thumb:hover {
  background-color: #cbd5e1;
}
</style>
