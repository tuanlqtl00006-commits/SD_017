<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import api from '../services/api'
import { useToast } from '../composables/useToast'
import { useAutoRefresh } from '../composables/useAutoRefresh'
import { formatDate, formatMoney, formatNgayGio, todayIso } from '../utils/format'
import { TRANG_THAI_HOA_DON, TT } from '../constants/hoaDon'
import {
  TT_HOAN_THANH, congNgay, gioLam, gomCot, khoangGuiMayChu, khungGioHienThi, kyTruoc, lamTronTran,
  laHoaDonCho, locTheoKhoang, nhanTienGon, phanTram, phanTramThayDoi, soNgay, theoLoaiDon, tinhKhoang, tongHop, tyLeCoMat, tyLeDungGio, xepHang,
} from '../utils/thongKe'
import DateInput from './common/DateInput.vue'
import BaseModal from './common/BaseModal.vue'
import { exportExcel } from '../utils/exportExcel'

const toast = useToast()
const hoaDonTai = ref([])
// Lọc theo chi nhánh (chỉ có khi cửa hàng mở từ hai chi nhánh); đơn không ghi chi nhánh là của chi nhánh chính nên máy chủ luôn ghi đủ
const idChiNhanh = ref('')
const hoaDon = computed(() => (idChiNhanh.value ? hoaDonTai.value.filter((h) => h.idChiNhanh === idChiNhanh.value) : hoaDonTai.value))
const loading = ref(true)
const homNay = ref(todayIso())

// Bộ lọc thống kê đồng bộ giữa thanh công cụ trên và nội dung hiển thị bên dưới (mặc định: Hôm nay, góp ý 16/11 [13:34])
const khoang = ref(1) // 1 | 7 | 30 | 90 | 0 (tất cả) | -1 (tự chọn / lịch tháng-năm)
const mocChon = ref('homNay') // 'tatCa' | 'homNay' | '7ngay' | 'thangNay' | 'thangTruoc' | 'namNay' | 'tuChon'
const tuChon = ref(todayIso())
const denChon = ref(todayIso())
const donViChon = ref('') // '' (tự động) | 'ngày' | 'tuần' | 'tháng'
const thuongHieuChon = ref('')
const tuKhoaSp = ref('')
const hienMoRong = ref(false)

const NUT_MOC_NHANH = [
  { ma: 'tatCa', nhan: 'Tất cả', v: 0 },
  { ma: 'homNay', nhan: 'Hôm nay', v: 1 },
  { ma: '7ngay', nhan: '7 ngày qua', v: 7 },
  { ma: 'thangNay', nhan: 'Tháng này', v: -1 },
  { ma: 'thangTruoc', nhan: 'Tháng trước', v: -1 },
  { ma: 'namNay', nhan: 'Năm nay', v: -1 },
]

const boDau = (s) =>
  String(s ?? '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim()

const ISO_RE = /^\d{4}-\d{2}-\d{2}$/

const MAU_TRANG_THAI = {
  [TT.DA_HUY]: '#e5484d',
  [TT.CHO_XAC_NHAN]: '#f5a524',
  [TT.DA_XAC_NHAN]: '#8bbdf5',
  [TT.CHO_LAY_HANG]: '#4a9af0',
  [TT.DANG_GIAO]: '#0977ec',
  [TT.GIAO_THAT_BAI]: '#e8751a',
  [TT.DA_GIAO]: '#1c2530',
  [TT.HOAN_THANH]: '#17a34a',
}
const TRANG_THAI = Object.fromEntries(
  Object.entries(MAU_TRANG_THAI).map(([ma, color]) => [ma, { label: TRANG_THAI_HOA_DON[ma].label, color }]),
)

// Chỉ tải hóa đơn trong khoảng đang xem + kỳ liền trước (để tính % so với kỳ trước), không tải toàn bộ hóa đơn mỗi lần mở:
// mặc định "Hôm nay" chỉ tải đơn của 2 ngày. "Tất cả" (không có ngày bắt đầu) mới tải hết.
// daTai: khoảng đã có trong hoaDon ('' = không giới hạn phía đó); đổi sang khoảng nằm trong khoảng đã tải thì không gọi lại máy chủ.
let daTai = null
const baoTrum = (ngoai, trong) =>
  !!ngoai && (!ngoai.tu || (!!trong.tu && trong.tu >= ngoai.tu)) && (!ngoai.den || (!!trong.den && trong.den <= ngoai.den))

// ngam = true: tải ngầm (tự cập nhật), lỗi thì giữ số đang hiện, không báo; lần tải cũ về chậm không đè lần mới
let lanTaiHd = 0
async function load(ngam = false, { kemGd3 = true } = {}) {
  const lan = ++lanTaiHd
  if (kemGd3) taiGd3()
  const khoangTai = { ...khoangCanTai.value }
  const loc = {}
  if (khoangTai.tu) loc.tuNgay = khoangTai.tu
  if (khoangTai.den) loc.denNgay = khoangTai.den
  try {
    const res = await api.get('/hoa-don', { params: { ...loc, page: 0, size: 2000 } })
    if (lan !== lanTaiHd) return
    const tatCa = [...(res?.data?.content ?? [])]
    const tongTrang = Number(res?.data?.totalPages ?? 1)
    for (let p = 1; p < tongTrang; p++) {
      const tiep = await api.get('/hoa-don', { params: { ...loc, page: p, size: 2000 } })
      if (lan !== lanTaiHd) return
      tatCa.push(...(tiep?.data?.content ?? []))
    }
    hoaDonTai.value = tatCa.filter((h) => !laHoaDonCho(h))
    daTai = khoangTai
    homNay.value = todayIso()
  } catch (e) {
    if (!ngam) toast.error(e.message || 'Không tải được dữ liệu thống kê.')
  } finally {
    if (lan === lanTaiHd) loading.value = false
  }
}
onMounted(() => load())
// Thống kê tải nhiều đơn nên tự cập nhật 30 giây một lần (vẫn tải lại ngay khi quay lại tab)
useAutoRefresh(() => load(true), 3000, { chuKyMs: 30_000, chuDe: ['hoa-don'] })

function chonMoc(m) {
  mocChon.value = m.ma
  const hn = homNay.value
  if (m.v > 0) {
    khoang.value = m.v
    tuChon.value = congNgay(hn, -(m.v - 1))
    denChon.value = hn
  } else if (m.v === 0) {
    khoang.value = 0
    tuChon.value = ''
    denChon.value = ''
  } else if (m.ma === 'thangNay') {
    khoang.value = -1
    tuChon.value = `${hn.slice(0, 7)}-01`
    denChon.value = hn
  } else if (m.ma === 'thangTruoc') {
    khoang.value = -1
    const [y, mo] = hn.slice(0, 7).split('-').map(Number)
    const dCuoi = new Date(y, mo - 1, 0, 12)
    const yT = dCuoi.getFullYear()
    const mT = String(dCuoi.getMonth() + 1).padStart(2, '0')
    const dT = String(dCuoi.getDate()).padStart(2, '0')
    tuChon.value = `${yT}-${mT}-01`
    denChon.value = `${yT}-${mT}-${dT}`
  } else if (m.ma === 'namNay') {
    khoang.value = -1
    tuChon.value = `${hn.slice(0, 4)}-01-01`
    denChon.value = hn
  } else {
    khoang.value = -1
    if (!tuChon.value && !denChon.value) {
      tuChon.value = congNgay(hn, -29)
      denChon.value = hn
    }
  }
}

function capNhatTuNgay(val) {
  tuChon.value = val
  khoang.value = -1
  mocChon.value = 'tuChon'
}

function capNhatDenNgay(val) {
  denChon.value = val
  khoang.value = -1
  mocChon.value = 'tuChon'
}

function datLaiBoLoc() {
  khoang.value = 1
  mocChon.value = 'homNay'
  tuChon.value = homNay.value
  denChon.value = homNay.value
  donViChon.value = ''
  thuongHieuChon.value = ''
  tuKhoaSp.value = ''
  idChiNhanh.value = ''
}

/* ----- Validate khoảng thời gian Tự chọn & các case khó ----- */
const canhBaoNgay = computed(() => {
  if (khoang.value !== -1) return null
  const tu = String(tuChon.value || '').trim()
  const den = String(denChon.value || '').trim()
  if (tu && !ISO_RE.test(tu)) {
    return { loai: 'loi', text: 'Định dạng "Từ ngày" không hợp lệ (cần YYYY-MM-DD).' }
  }
  if (den && !ISO_RE.test(den)) {
    return { loai: 'loi', text: 'Định dạng "Đến ngày" không hợp lệ (cần YYYY-MM-DD).' }
  }
  if ((tu && tu < '2000-01-01') || (den && den < '2000-01-01')) {
    return {
      loai: 'quaXa',
      text: 'Năm chọn quá xa trong quá khứ (trước năm 2000). Vui lòng chọn mốc từ năm 2000 trở lại đây.',
    }
  }
  if (tu && den && tu > den) {
    return {
      loai: 'daoNguoc',
      text: `"Từ ngày" (${formatDate(tu)}) đang lớn hơn "Đến ngày" (${formatDate(den)}). Hệ thống đã tự động đảo lại thành ${formatDate(den)} – ${formatDate(tu)}.`,
    }
  }
  if ((tu && tu > homNay.value) || (den && den > homNay.value)) {
    return {
      loai: 'tuongLai',
      text: `Khoảng ngày đang chọn vượt quá ngày hiện tại (${formatDate(homNay.value)}).`,
    }
  }
  return null
})

function chuanHoaKhoangNgay() {
  if (tuChon.value && tuChon.value < '2000-01-01') tuChon.value = '2020-01-01'
  if (denChon.value && denChon.value < '2000-01-01') denChon.value = homNay.value
  if (tuChon.value && denChon.value && tuChon.value > denChon.value) {
    const tmp = tuChon.value
    tuChon.value = denChon.value
    denChon.value = tmp
  }
  if (denChon.value && denChon.value > homNay.value) denChon.value = homNay.value
  if (tuChon.value && tuChon.value > homNay.value) tuChon.value = homNay.value
}

const kq = computed(() => tinhKhoang(khoang.value, tuChon.value, denChon.value, homNay.value))
const trongKhoang = computed(() => locTheoKhoang(hoaDon.value, kq.value.tu, kq.value.den))
const tk = computed(() => tongHop(trongKhoang.value))
const ky = computed(() => kyTruoc(kq.value.tu, kq.value.den))
const tkTruoc = computed(() => (ky.value ? tongHop(locTheoKhoang(hoaDon.value, ky.value.tu, ky.value.den)) : null))
const khoangCanTai = computed(() => ({ tu: ky.value ? ky.value.tu : kq.value.tu, den: kq.value.den }))
// Đổi mốc / ngày sang khoảng chưa tải: tải khoảng mới (thẻ số hiện "…" trong lúc tải, không hiện số của khoảng cũ).
// Không gọi lại /thong-ke ở đây vì taiGd3 đã tự theo dõi khoảng ngày.
watch(khoangCanTai, (k) => {
  if (daTai === null || baoTrum(daTai, k)) return
  loading.value = true
  load(false, { kemGd3: false })
})
const moTaKhoang = computed(() => {
  const { tu, den } = kq.value
  if (!tu && !den) return 'Toàn bộ thời gian'
  if (tu && den) return tu === den ? `từ ngày ${formatDate(tu)}` : `${formatDate(tu)} – ${formatDate(den)}`
  return tu ? `từ ngày ${formatDate(tu)}` : `đến ngày ${formatDate(den)}`
})

const pct = (x) => `${(Math.round(x * 10) / 10).toString().replace('.', ',')}%`

function soSanh(nay, truoc, xauKhiTang = false) {
  if (!tkTruoc.value) return null
  const p = phanTramThayDoi(nay, truoc)
  if (p === null) return { text: 'Kỳ trước chưa có', huong: '' }
  if (Math.abs(p) < 0.05) return { text: 'Không đổi', huong: '' }
  const tang = p > 0
  return { text: `${tang ? '▲' : '▼'} ${pct(Math.abs(p))}`, huong: tang !== xauKhiTang ? 'tot' : 'xau' }
}

// Cô review 04/11: bỏ hết dòng chữ nhỏ dưới các thẻ (chỉ còn tên, số liệu và so với kỳ trước).
// Thẻ "Doanh thu thực tế" bấm vào hiện doanh thu tiền mặt & chuyển khoản; thẻ đơn bấm vào mở bảng danh sách đơn.
const kpi = computed(() => {
  const a = tk.value
  const b = tkTruoc.value ?? {}
  return [
    { label: 'Doanh thu thực tế', value: formatMoney(a.doanhThu), icon: 'bi-cash-coin', tone: 'blue', so: soSanh(a.doanhThu, b.doanhThu), chiTietDt: 'doanhThu' },
    { label: 'Doanh thu dự kiến', value: formatMoney(a.doanhThuDuKien), icon: 'bi-graph-up-arrow', tone: 'sky', so: soSanh(a.doanhThuDuKien, b.doanhThuDuKien) },
    { label: 'Đơn hoàn thành', value: `${a.hoanThanh}/${a.tongDon}`, icon: 'bi-check2-circle', tone: 'green', so: soSanh(a.hoanThanh, b.hoanThanh), dsDon: 'hoanThanh' },
    { label: 'Đơn đã hủy', value: a.huy, icon: 'bi-x-circle', tone: 'rose', so: soSanh(a.huy, b.huy, true), dsDon: 'huy' },
  ]
})

/* ----- Chi tiết doanh thu thực tế (Tiền mặt & Chuyển khoản) + Danh sách đơn khi bấm thẻ KPI ----- */
const DS_DON = {
  hoanThanh: { tieuDe: 'Đơn hoàn thành', loc: (h) => h.trangThai === TT.HOAN_THANH },
  huy: { tieuDe: 'Đơn đã hủy', loc: (h) => h.trangThai === TT.DA_HUY },
}
const LOAI_DON_LOC = [
  { ma: '', nhan: 'Tất cả' },
  { ma: 'Trực tuyến', nhan: 'Đơn online' },
  { ma: 'Tại quầy', nhan: 'Đơn tại quầy' },
]
const doanhThuMo = ref(false)
const dsDonMo = ref('') // '' | 'hoanThanh' | 'huy'
const loaiDonLoc = ref('')
function moDsDon(ma) {
  if (!ma) return
  dsDonMo.value = ma
  loaiDonLoc.value = ''
}
function bamTheKpi(k) {
  if (k.dsDon) moDsDon(k.dsDon)
  else if (k.chiTietDt === 'doanhThu') doanhThuMo.value = true
}
const donCuaThe = computed(() => {
  const cfg = DS_DON[dsDonMo.value]
  return cfg ? trongKhoang.value.filter(cfg.loc).sort((x, y) => String(y.ngayTao).localeCompare(String(x.ngayTao))) : []
})
const khopLoaiDon = (h, ma) => (!ma ? true : ma === 'Trực tuyến' ? h.loaiDon === 'Trực tuyến' || h.loaiDon === 'Online' : h.loaiDon === ma)
const demLoaiDon = (ma) => donCuaThe.value.filter((h) => khopLoaiDon(h, ma)).length
const donHienThi = computed(() => donCuaThe.value.filter((h) => khopLoaiDon(h, loaiDonLoc.value)))
const giaTriDon = (h) => (dsDonMo.value === 'hoanThanh' ? Number(h?.doanhThu ?? h?.tongTien ?? 0) : Number(h?.tongTien ?? 0))
const tongTienDonHienThi = computed(() => donHienThi.value.reduce((s, h) => s + giaTriDon(h), 0))

/* ----- Biểu đồ cột Doanh thu theo ngày / tuần / tháng (điều khiển từ ô THỐNG KÊ) ----- */
const bieuDo = computed(() => gomCot(hoaDon.value, kq.value.tu, kq.value.den, homNay.value, donViChon.value))
const tatCaCot = computed(() => bieuDo.value.cot)
const cotCoDoanhThu = computed(() => tatCaCot.value.filter((x) => x.v > 0))
const chiHienCoDt = ref(true)
const coCotTrong = computed(() => tatCaCot.value.length > cotCoDoanhThu.value.length && cotCoDoanhThu.value.length > 0)
const cot = computed(() => (chiHienCoDt.value && cotCoDoanhThu.value.length ? cotCoDoanhThu.value : tatCaCot.value))
const coDoanhThu = computed(() => cotCoDoanhThu.value.length > 0)
const dinhBieuDo = computed(() => cotCoDoanhThu.value.reduce((max, x) => (x.v > (max?.v ?? 0) ? x : max), null))
const hoverCotIdx = ref(null)
const cotHover = computed(() => {
  const i = hoverCotIdx.value
  if (i === null || i < 0 || i >= cot.value.length) return null
  const item = cot.value[i]
  return { ...item, idx: i, cx: PAD.l + i * rongCot.value + rongCot.value / 2 }
})
const W = 860, H = 300, PAD = { l: 60, r: 20, t: 34, b: 48 }
function tinhTranBieuDo(max) {
  if (!(max > 0)) return 1
  const mucTieu = max * 1.08
  const mu = 10 ** Math.floor(Math.log10(mucTieu))
  const f = mucTieu / mu
  const bac = [1, 1.2, 1.6, 2, 2.4, 3, 4, 5, 6, 8, 10]
  const chon = bac.find((b) => b >= f) ?? 10
  return Math.round(chon * mu)
}
const vMax = computed(() => tinhTranBieuDo(Math.max(...cot.value.map((x) => x.v), 0)))
const rongCot = computed(() => (W - PAD.l - PAD.r) / Math.max(cot.value.length, 1))
const rongThanh = computed(() => Math.min(rongCot.value * 0.52, 52))
const cao = (v) => (v > 0 ? Math.max((v / vMax.value) * (H - PAD.t - PAD.b), 6) : 0)
const ticks = computed(() => [0, 0.25, 0.5, 0.75, 1].map((t) => ({ t, y: H - PAD.b - t * (H - PAD.t - PAD.b), nhan: nhanTienGon(vMax.value * t) })))
function nhanTienCot(v) {
  if (!v) return ''
  const ty = 1_000_000_000, tr = 1_000_000, k = 1_000
  const gon = (x, dv) => `${Number(x.toFixed(2)).toString().replace('.', ',')}${dv}`
  if (v >= ty) return gon(v / ty, ' tỷ')
  if (v >= tr) return gon(v / tr, 'tr')
  if (v >= k) return gon(v / k, 'k')
  return String(v)
}
const nhanTruc = computed(() => {
  const ds = cot.value
  const n = ds.length
  if (!n) return []
  // Nếu số cột <= 16 thì hiển thị đầy đủ 100% nhãn trục ngang
  if (n <= 16) return ds.map((x) => x.nhan)

  const chon = new Set()
  for (let i = 0; i < n; i++) {
    if (ds[i].v > 0) chon.add(i)
  }
  if (!chon.has(0) && !chon.has(1)) chon.add(0)
  if (!chon.has(n - 1) && !chon.has(n - 2)) chon.add(n - 1)

  const Neo = [...chon].sort((a, b) => a - b)
  if (!Neo.length) {
    Neo.push(0, n - 1)
    chon.add(0)
    chon.add(n - 1)
  } else {
    if (Neo[0] >= 3) {
      chon.add(0)
      Neo.unshift(0)
    }
    if (n - 1 - Neo[Neo.length - 1] >= 3) {
      chon.add(n - 1)
      Neo.push(n - 1)
    }
  }
  for (let idx = 0; idx < Neo.length - 1; idx++) {
    const a = Neo[idx]
    const b = Neo[idx + 1]
    const gap = b - a
    if (gap >= 4) {
      const soKhoang = Math.max(2, Math.round(gap / 3.5))
      for (let m = 1; m < soKhoang; m++) {
        chon.add(Math.round(a + (gap * m) / soKhoang))
      }
    }
  }
  return ds.map((x, i) => (chon.has(i) ? x.nhan : ''))
})
const nhanGiaTri = computed(() => {
  const ds = cot.value
  const n = ds.length
  const daDat = []
  return ds.map((x, i) => {
    if (!(x.v > 0)) return null
    const cx = PAD.l + i * rongCot.value + rongCot.value / 2
    let cy = H - PAD.b - cao(x.v) - 8
    // Khi <= 8 cột: hiển thị số tiền chính xác tuyệt đối (VD: 5.372.500 ₫); khi nhiều cột: hiển thị rút gọn 2 chữ số thập phân (5,37tr)
    const text = n <= 8 ? formatMoney(x.v) : nhanTienCot(x.v)
    if (daDat.some((p) => Math.abs(cx - p.x) < 28 && Math.abs(cy - p.y) < 12)) {
      cy = Math.max(12, cy - 12)
    }
    daDat.push({ x: cx, y: cy })
    return { text, y: cy }
  })
})

/* ----- Cơ cấu trạng thái (vòng) ----- */
const cauTrucTT = computed(() => {
  const tong = trongKhoang.value.length
  return Object.entries(TRANG_THAI).map(([k, t]) => {
    const so = trongKhoang.value.filter((h) => h.trangThai === Number(k)).length
    return { ...t, so, pct: tong ? (so / tong) * 100 : 0 }
  })
})
const donut = computed(() => {
  let acc = 0
  const parts = cauTrucTT.value.filter((t) => t.so).map((t) => { const a = acc; acc += t.pct; return `${t.color} ${a}% ${acc}%` })
  return parts.length ? `conic-gradient(${parts.join(',')})` : 'conic-gradient(#e3eaf3 0 100%)'
})

const theoLoai = computed(() => theoLoaiDon(trongKhoang.value))
const topNhanVien = computed(() => xepHang(trongKhoang.value, (h) => h.tenNhanVien))
const topKhach = computed(() => xepHang(trongKhoang.value, (h) => h.tenKhachHang))
const ngayHienThi = (v) => { const s = String(v ?? '').slice(0, 10); return s ? formatDate(s) : '' }

/* ----- Dữ liệu từ GET /api/thong-ke ----- */
const gd3 = ref({})
const dangTaiGd3 = ref(true)
const loiGd3 = ref('')
const khoangGd3 = computed(() => khoangGuiMayChu(kq.value.tu, kq.value.den, homNay.value))
let lanTai = 0
async function taiGd3() {
  const lan = ++lanTai
  try {
    const { tuNgay, denNgay } = khoangGd3.value
    const res = await api.get('/thong-ke', { params: { tuNgay, denNgay, ...(idChiNhanh.value ? { idChiNhanh: idChiNhanh.value } : {}) } })
    if (lan !== lanTai) return
    gd3.value = res?.data && typeof res.data === 'object' ? res.data : {}
    loiGd3.value = ''
  } catch (e) {
    if (lan === lanTai) loiGd3.value = e.message || 'Không tải được dữ liệu thống kê.'
  } finally {
    if (lan === lanTai) dangTaiGd3.value = false
  }
}
watch(() => [khoangGd3.value.tuNgay, khoangGd3.value.denNgay, idChiNhanh.value], taiGd3)

// Doanh thu từng chi nhánh trong khoảng ngày (luôn đủ mọi chi nhánh để so sánh, không theo ô lọc chi nhánh)
const theoChiNhanh = computed(() => {
  const ds = Array.isArray(gd3.value.theoChiNhanh) ? gd3.value.theoChiNhanh : []
  const tong = ds.reduce((s, c) => s + Number(c.doanhThu || 0), 0)
  return ds.map((c) => ({ ...c, pct: phanTram(c.doanhThu, tong) }))
})
const tenChiNhanhChon = computed(() => theoChiNhanh.value.find((c) => c.id === idChiNhanh.value)?.ten || '')

const banChayGoc = computed(() => (Array.isArray(gd3.value.sanPhamBanChay) ? gd3.value.sanPhamBanChay : []))
const sapHetGoc = computed(() => (Array.isArray(gd3.value.sapHetHang) ? gd3.value.sapHetHang : []))

// Danh sách thương hiệu cho ô lọc THƯƠNG HIỆU trên bộ lọc
const dsThuongHieu = computed(() => {
  const tap = new Set()
  for (const p of banChayGoc.value) if (p.thuongHieu) tap.add(String(p.thuongHieu).trim())
  for (const s of sapHetGoc.value) if (s.thuongHieu) tap.add(String(s.thuongHieu).trim())
  return [...tap].filter(Boolean).sort((a, b) => a.localeCompare(b, 'vi'))
})

// Map tên sản phẩm -> thương hiệu để lọc bảng Sắp hết hàng theo thương hiệu
const mapThuongHieuTheoSp = computed(() => {
  const m = new Map()
  for (const p of banChayGoc.value) if (p.idSanPham && p.thuongHieu) m.set(p.idSanPham, p.thuongHieu)
  return m
})

// Lọc Sản phẩm bán chạy & Sắp hết hàng theo đúng ô THƯƠNG HIỆU và TÌM SẢN PHẨM trên bộ lọc
const banChay = computed(() => {
  const th = thuongHieuChon.value.trim()
  const kw = boDau(tuKhoaSp.value)
  return banChayGoc.value.filter((p) => {
    const khopTh = !th || String(p.thuongHieu || '').trim() === th
    const khopKw = !kw || boDau(`${p.maSanPham || ''} ${p.tenSanPham || ''} ${p.phanLoaiBanChay || ''} ${p.thuongHieu || ''}`).includes(kw)
    return khopTh && khopKw
  })
})

const sapHet = computed(() => {
  const th = thuongHieuChon.value.trim()
  const kw = boDau(tuKhoaSp.value)
  return sapHetGoc.value.filter((c) => {
    const tenTh = c.thuongHieu || mapThuongHieuTheoSp.value.get(c.idSanPham) || ''
    const khopTh = !th || String(tenTh).trim() === th
    const khopKw = !kw || boDau(`${c.ma || ''} ${c.tenSanPham || ''} ${c.phanLoai || ''} ${tenTh}`).includes(kw)
    return khopTh && khopKw
  })
})

const laTienMat = (p) => {
  const ma = String(p?.ma || '').toUpperCase()
  const ten = boDau(p?.ten || '')
  return ma === 'PT01' || (ten.includes('tien mat') && !ten.includes('chuyen khoan'))
}

const laChuyenKhoan = (p) => {
  const ma = String(p?.ma || '').toUpperCase()
  const ten = boDau(p?.ten || '')
  if (ma === 'PT05' || (ten.includes('tien mat') && ten.includes('chuyen khoan'))) return false
  return (
    ma === 'PT02' ||
    ma === 'PT04' ||
    ten.includes('chuyen khoan') ||
    ten.includes('ngan hang') ||
    ten.includes('vnpay') ||
    ten.includes('vietqr') ||
    ten.includes('qr')
  )
}

const laCod = (p) => {
  const ma = String(p?.ma || '').toUpperCase()
  const ten = boDau(p?.ten || '')
  return ma === 'PT03' || ten.includes('cod') || ten.includes('nhan hang')
}

const laNhomTienMat = (p) => laTienMat(p) || (!laChuyenKhoan(p) && laCod(p))
const laVnPay = (p) => {
  const ma = String(p?.ma || '').toUpperCase()
  const ten = boDau(p?.ten || '')
  return ma === 'PT04' || ten.includes('vnpay')
}

const theoPtGoc = computed(() => (Array.isArray(gd3.value.theoPhuongThuc) ? gd3.value.theoPhuongThuc : []))
const tongTienPt = computed(() => theoPtGoc.value.reduce((s, x) => s + (Number(x.soTien) || 0), 0))

// Gộp COD (cũng thu tiền mặt khi giao) vào Tiền mặt ở cả danh sách phương thức thanh toán & thẻ tổng quan
const theoPt = computed(() => {
  const tong = tongTienPt.value
  const danhSach = []
  let mucTienMat = null
  for (const x of theoPtGoc.value) {
    const tien = Number(x.soTien) || 0
    const don = Number(x.soDon) || 0
    if (laNhomTienMat(x)) {
      if (!mucTienMat) {
        mucTienMat = { ma: 'PT01', ten: 'Tiền mặt', soTien: 0, soDon: 0 }
        danhSach.push(mucTienMat)
      }
      mucTienMat.soTien += tien
      mucTienMat.soDon += don
    } else {
      danhSach.push({ ...x, soTien: tien, soDon: don })
    }
  }
  return danhSach
    .sort((a, b) => b.soTien - a.soTien || b.soDon - a.soDon)
    .map((x) => ({ ...x, pct: phanTram(x.soTien, tong) }))
})

const tongTienMat = computed(() => theoPtGoc.value.filter(laNhomTienMat).reduce((s, x) => s + (Number(x.soTien) || 0), 0))
const tongSoDonTienMat = computed(() => theoPtGoc.value.filter(laNhomTienMat).reduce((s, x) => s + (Number(x.soDon) || 0), 0))
const tongSoDonCod = computed(() => theoPtGoc.value.filter((p) => !laChuyenKhoan(p) && laCod(p)).reduce((s, x) => s + (Number(x.soDon) || 0), 0))
const tyLeTienMat = computed(() => (tongTienPt.value > 0 ? phanTram(tongTienMat.value, tongTienPt.value) : 0))

const tongChuyenKhoan = computed(() => theoPtGoc.value.filter(laChuyenKhoan).reduce((s, x) => s + (Number(x.soTien) || 0), 0))
const tongSoDonChuyenKhoan = computed(() => theoPtGoc.value.filter(laChuyenKhoan).reduce((s, x) => s + (Number(x.soDon) || 0), 0))
const tongSoDonVnPay = computed(() => theoPtGoc.value.filter(laVnPay).reduce((s, x) => s + (Number(x.soDon) || 0), 0))
const tyLeChuyenKhoan = computed(() => (tongTienPt.value > 0 ? phanTram(tongChuyenKhoan.value, tongTienPt.value) : 0))

function layIconPhuongThuc(p) {
  if (laTienMat(p)) return 'bi bi-cash-stack text-success'
  if (laChuyenKhoan(p)) return 'bi bi-credit-card-2-front-fill text-primary'
  if (laCod(p)) return 'bi bi-box-seam-fill text-secondary'
  return 'bi bi-wallet2 text-dark'
}

const theoCa = computed(() => {
  const ds = Array.isArray(gd3.value.theoCa) ? gd3.value.theoCa : []
  const max = Math.max(1, ...ds.map((x) => Number(x.doanhThu) || 0))
  return ds.map((x) => ({ ...x, pct: ((Number(x.doanhThu) || 0) / max) * 100 }))
})
const theoGio = computed(() => {
  const ds = khungGioHienThi(Array.isArray(gd3.value.theoGio) ? gd3.value.theoGio : [])
  const max = Math.max(1, ...ds.map((x) => Number(x.soDon) || 0))
  return ds.map((x) => ({ ...x, pct: ((Number(x.soDon) || 0) / max) * 100 }))
})
const gioDongNhat = computed(() => theoGio.value.reduce((m, x) => (Number(x.soDon) > Number(m?.soDon ?? 0) ? x : m), null))
const chuyenCan = computed(() => (Array.isArray(gd3.value.chuyenCan) ? gd3.value.chuyenCan : []))
const giaoCa = computed(() => gd3.value.giaoCa ?? { soCaDaGiao: 0, soCaLech: 0, tongThieu: 0, tongThua: 0, caLech: [] })
const pctGon = (v) => (v === null || v === undefined ? '—' : `${String(v).replace('.', ',')}%`)

/* ----- Xuất Excel chuyên nghiệp & đầy đủ nội dung (tập trung Tổng doanh thu, Tổng đơn hàng, Sản phẩm, Nhân viên, Khách hàng) ----- */
function xuatExcel() {
  const a = tk.value
  const b = tkTruoc.value
  const C = (header, key, width = 18, opts = {}) => ({ header, key, width, ...opts })
  const bienDong = (nay, truoc) => {
    if (!b) return '—'
    const p = phanTramThayDoi(nay, truoc)
    if (p === null) return truoc === 0 && nay > 0 ? '+100%' : '—'
    if (Math.abs(p) < 0.05) return '0%'
    return `${p > 0 ? '+' : ''}${String(Math.round(p * 10) / 10).replace('.', ',')}%`
  }
  const phuDeChung = `Kỳ thống kê: ${moTaKhoang.value}${tenChiNhanhChon.value ? `  |  Chi nhánh: ${tenChiNhanhChon.value}` : ''}  |  Thương hiệu: ${thuongHieuChon.value || 'Tất cả thương hiệu'}  |  Từ khóa: ${tuKhoaSp.value || 'Không lọc'}  |  Ngày xuất: ${formatDate(homNay.value)}`
  const nhanKyTruoc = ky.value ? `${formatDate(ky.value.tu)} – ${formatDate(ky.value.den)}` : 'Không áp dụng'

  const dsCot = tatCaCot.value.length ? tatCaCot.value : cot.value
  const tongDtCot = dsCot.reduce((s, x) => s + (Number(x.v) || 0), 0)
  const tongDonCot = dsCot.reduce((s, x) => s + (Number(x.so) || 0), 0)

  const tongDonLoai = theoLoai.value.reduce((s, x) => s + (Number(x.so) || 0), 0)
  const tongDtLoai = theoLoai.value.reduce((s, x) => s + (Number(x.v) || 0), 0)

  const tongSlBanChay = banChay.value.reduce((s, x) => s + (Number(x.soLuong) || 0), 0)
  const tongDonBanChay = banChay.value.reduce((s, x) => s + (Number(x.soDon) || 0), 0)
  const tongDtBanChay = banChay.value.reduce((s, x) => s + (Number(x.doanhThu) || 0), 0)

  const tongTonSapHet = sapHet.value.reduce((s, x) => s + (Number(x.tonKho) || 0), 0)

  const tongDonNv = topNhanVien.value.reduce((s, x) => s + (Number(x.so) || 0), 0)
  const tongDtNv = topNhanVien.value.reduce((s, x) => s + (Number(x.v) || 0), 0)

  const tongDonKh = topKhach.value.reduce((s, x) => s + (Number(x.so) || 0), 0)
  const tongDtKh = topKhach.value.reduce((s, x) => s + (Number(x.v) || 0), 0)
  const coLocSp = Boolean(thuongHieuChon.value || tuKhoaSp.value)
  const soHetHangHien = coLocSp ? sapHet.value.filter((x) => Number(x.tonKho) <= 0).length : (gd3.value.soHetHang ?? 0)
  const lech1NamPt = khoangGd3.value.catBot && tongTienPt.value !== a.doanhThu
  const ghiChu1NamPt = lech1NamPt ? '; tính trong 1 năm gần nhất' : ''

  const sheets = [
    {
      sheetName: 'Tổng quan',
      title: 'I. BÁO CÁO TỔNG QUAN KẾT QUẢ KINH DOANH',
      subtitle: phuDeChung,
      columns: [
        C('STT', 'stt', 8, { align: 'center' }),
        C('Nhóm chỉ số', 'nhom', 22),
        C('Chỉ số thống kê', 'ten', 34),
        C('Kỳ báo cáo', 'gt', 22, { money: true }),
        C('Kỳ liền trước', 'truoc', 22, { money: true }),
        C('Biến động (±%)', 'bienDong', 16, { align: 'center' }),
        C('Diễn giải & Ghi chú', 'ghiChu', 48),
      ],
      rows: [
        { _isSection: true, title: '1. THÔNG TIN KỲ BÁO CÁO & BỘ LỌC' },
        { stt: 1, nhom: 'Bộ lọc', ten: 'Khoảng thời gian báo cáo', gt: moTaKhoang.value, truoc: nhanKyTruoc, bienDong: '—', ghiChu: 'Khoảng ngày áp dụng cho toàn bộ số liệu trong file' },
        { stt: 2, nhom: 'Bộ lọc', ten: 'Thương hiệu / Từ khóa lọc', gt: thuongHieuChon.value || 'Tất cả thương hiệu', truoc: tuKhoaSp.value || 'Không lọc', bienDong: '—', ghiChu: 'Điều kiện lọc chi tiết theo thương hiệu và sản phẩm' },
        { _isSection: true, title: '2. CHỈ SỐ TỔNG DOANH THU & GIÁ TRỊ ĐƠN HÀNG (VNĐ)' },
        { stt: 3, nhom: 'Doanh thu', ten: 'Tổng doanh thu thực tế', gt: a.doanhThu, truoc: b ? b.doanhThu : '—', bienDong: bienDong(a.doanhThu, b?.doanhThu), ghiChu: 'Chỉ tính đơn đã hoàn thành, không bao gồm phí vận chuyển' },
        { stt: '3a', nhom: 'Doanh thu', ten: '• Trong đó: Doanh thu tiền mặt', gt: tongTienMat.value, truoc: '—', bienDong: '—', ghiChu: `${tongSoDonTienMat.value} đơn thanh toán tiền mặt${tongSoDonCod.value > 0 ? ` (gồm ${tongSoDonCod.value} đơn COD)` : ''} (${pctGon(tyLeTienMat.value)})${ghiChu1NamPt}` },
        { stt: '3b', nhom: 'Doanh thu', ten: '• Trong đó: Doanh thu chuyển khoản', gt: tongChuyenKhoan.value, truoc: '—', bienDong: '—', ghiChu: `${tongSoDonChuyenKhoan.value} đơn thanh toán chuyển khoản${tongSoDonVnPay.value > 0 ? ` (gồm ${tongSoDonVnPay.value} đơn VNPay)` : ''} (${pctGon(tyLeChuyenKhoan.value)})${ghiChu1NamPt}` },
        { stt: 4, nhom: 'Doanh thu', ten: 'Tổng doanh thu dự kiến', gt: a.doanhThuDuKien, truoc: b ? b.doanhThuDuKien : '—', bienDong: bienDong(a.doanhThuDuKien, b?.doanhThuDuKien), ghiChu: 'Gồm mọi đơn hợp lệ chưa hủy (đang xử lý, đang giao, hoàn thành)' },
        { stt: 5, nhom: 'Doanh thu', ten: 'Doanh thu đang xử lý / chờ thu', gt: Math.max(0, a.doanhThuDuKien - a.doanhThu), truoc: b ? Math.max(0, b.doanhThuDuKien - b.doanhThu) : '—', bienDong: '—', ghiChu: 'Phần chênh lệch giữa doanh thu dự kiến và doanh thu thực tế' },
        { stt: 6, nhom: 'Hiệu quả đơn', ten: 'Giá trị trung bình / đơn hoàn thành', gt: a.trungBinh, truoc: b ? b.trungBinh : '—', bienDong: bienDong(a.trungBinh, b?.trungBinh), ghiChu: 'Tổng doanh thu thực tế chia cho tổng số đơn hoàn thành' },
        { _isSection: true, title: '3. CHỈ SỐ TỔNG ĐƠN HÀNG & TỶ LỆ VẬN HÀNH' },
        { stt: 7, nhom: 'Đơn hàng', ten: 'Tổng số đơn hàng phát sinh', gt: `${a.tongDon} đơn`, truoc: b ? `${b.tongDon} đơn` : '—', bienDong: bienDong(a.tongDon, b?.tongDon), ghiChu: 'Tổng đơn hợp lệ (không tính hóa đơn chờ tại quầy)' },
        { stt: 8, nhom: 'Đơn hàng', ten: 'Đơn hàng đã hoàn thành', gt: `${a.hoanThanh} đơn`, truoc: b ? `${b.hoanThanh} đơn` : '—', bienDong: bienDong(a.hoanThanh, b?.hoanThanh), ghiChu: `Tỷ lệ hoàn thành: ${pct(a.tyLeHoanThanh)} tổng số đơn` },
        { stt: 9, nhom: 'Đơn hàng', ten: 'Đơn hàng đang xử lý / đang giao', gt: `${Math.max(0, a.tongDon - a.hoanThanh - a.huy)} đơn`, truoc: b ? `${Math.max(0, b.tongDon - b.hoanThanh - b.huy)} đơn` : '—', bienDong: '—', ghiChu: 'Đơn chờ xác nhận, đã xác nhận, chờ lấy hàng hoặc đang giao' },
        { stt: 10, nhom: 'Đơn hàng', ten: 'Đơn hàng đã hủy', gt: `${a.huy} đơn`, truoc: b ? `${b.huy} đơn` : '—', bienDong: bienDong(a.huy, b?.huy), ghiChu: `Tỷ lệ hủy đơn: ${pct(a.tyLeHuy)} tổng số đơn` },
        { _isSection: true, title: '4. CẢNH BÁO TỒN KHO SẢN PHẨM' },
        { stt: 11, nhom: 'Kho hàng', ten: 'Số biến thể sắp hết / hết hàng', gt: `${sapHet.value.length} biến thể`, truoc: `Hết hàng: ${soHetHangHien}`, bienDong: '—', ghiChu: `Ngưỡng cảnh báo tồn kho ≤ ${gd3.value.nguongSapHet ?? 5} sản phẩm` },
      ],
    },
    {
      sheetName: `Doanh thu theo ${bieuDo.value.donVi}`,
      title: `II. BIẾN ĐỘNG DOANH THU THEO ${bieuDo.value.donVi.toUpperCase()}`,
      subtitle: phuDeChung,
      columns: [
        C('STT', 'stt', 8, { align: 'center' }),
        C('Mốc thời gian', 'nhan', 18, { align: 'center' }),
        C('Từ ngày', 'tuNgay', 15, { align: 'center' }),
        C('Đến ngày', 'denNgay', 15, { align: 'center' }),
        C('Số đơn hoàn thành', 'so', 20, { number: true }),
        C('Doanh thu thực tế (₫)', 'v', 24, { money: true }),
        C('Giá trị TB / đơn (₫)', 'tb', 22, { money: true }),
        C('Tỷ trọng DT (%)', 'tyTrong', 18, { align: 'right' }),
      ],
      rows: dsCot.map((c, idx) => ({
        stt: idx + 1,
        nhan: c.nhan,
        tuNgay: ngayHienThi(c.tu),
        denNgay: ngayHienThi(c.den),
        so: Number(c.so) || 0,
        v: Number(c.v) || 0,
        tb: c.so > 0 ? Math.round(c.v / c.so) : 0,
        tyTrong: pct(phanTram(c.v, tongDtCot)),
      })),
      totalRow: {
        stt: '',
        nhan: 'TỔNG CỘNG',
        tuNgay: '',
        denNgay: '',
        so: tongDonCot,
        v: tongDtCot,
        tb: tongDonCot > 0 ? Math.round(tongDtCot / tongDonCot) : 0,
        tyTrong: tongDtCot > 0 ? '100%' : '0%',
      },
    },
    {
      sheetName: 'Trạng thái đơn',
      title: 'III. CƠ CẤU TRẠNG THÁI ĐƠN HÀNG TRONG KỲ',
      subtitle: phuDeChung,
      columns: [
        C('STT', 'stt', 8, { align: 'center' }),
        C('Trạng thái đơn hàng', 'label', 30),
        C('Số lượng đơn', 'so', 20, { number: true }),
        C('Tỷ trọng (%)', 'tyTrong', 18, { align: 'right' }),
        C('Ghi chú vận hành', 'ghiChu', 44),
      ],
      rows: cauTrucTT.value.map((t, idx) => ({
        stt: idx + 1,
        label: t.label,
        so: Number(t.so) || 0,
        tyTrong: pct(t.pct),
        ghiChu:
          t.label === 'Hoàn thành'
            ? 'Đơn đã thanh toán và ghi nhận vào doanh thu thực tế'
            : t.label === 'Đã hủy'
              ? 'Đơn bị hủy, không tính doanh thu'
              : 'Đơn đang trong quy trình xử lý / vận chuyển',
      })),
      totalRow: {
        stt: '',
        label: 'TỔNG CỘNG',
        so: a.tongDon,
        tyTrong: a.tongDon > 0 ? '100%' : '0%',
        ghiChu: '',
      },
    },
    {
      sheetName: 'Phương thức thanh toán',
      title: 'IV. DOANH THU THEO PHƯƠNG THỨC THANH TOÁN',
      subtitle: phuDeChung,
      columns: [
        C('STT', 'stt', 8, { align: 'center' }),
        C('Phương thức thanh toán', 'ten', 28),
        C('Số đơn hoàn thành', 'so', 20, { number: true }),
        C('Doanh thu thực tế (₫)', 'v', 24, { money: true }),
        C('Giá trị TB / đơn (₫)', 'tb', 22, { money: true }),
        C('Tỷ trọng DT (%)', 'pct', 18, { align: 'right' }),
      ],
      rows: theoPt.value.map((p, idx) => ({
        stt: idx + 1,
        ten: p.ten,
        so: Number(p.soDon) || 0,
        v: Number(p.soTien) || 0,
        tb: p.soDon > 0 ? Math.round(p.soTien / p.soDon) : 0,
        pct: pctGon(p.pct),
      })),
      totalRow: {
        stt: '',
        ten: 'TỔNG CỘNG',
        so: theoPt.value.reduce((s, x) => s + (Number(x.soDon) || 0), 0),
        v: tongTienPt.value,
        tb: theoPt.value.reduce((s, x) => s + (Number(x.soDon) || 0), 0) > 0
          ? Math.round(tongTienPt.value / theoPt.value.reduce((s, x) => s + (Number(x.soDon) || 0), 0))
          : 0,
        pct: tongTienPt.value > 0 ? '100%' : '0%',
      },
    },
    ...(theoChiNhanh.value.length > 1
      ? [{
          sheetName: 'Theo chi nhánh',
          title: 'DOANH THU THEO CHI NHÁNH',
          subtitle: phuDeChung,
          columns: [
            C('STT', 'stt', 8, { align: 'center' }),
            C('Chi nhánh', 'ten', 32),
            C('Số đơn hoàn thành', 'so', 20, { number: true }),
            C('Doanh thu thực tế (₫)', 'v', 24, { money: true }),
            C('Tỷ trọng DT (%)', 'pct', 18, { align: 'right' }),
          ],
          rows: theoChiNhanh.value.map((c, idx) => ({ stt: idx + 1, ten: c.ten, so: Number(c.soDon) || 0, v: Number(c.doanhThu) || 0, pct: pct(c.pct) })),
        }]
      : []),
    {
      sheetName: 'Theo loại đơn',
      title: 'V. DOANH THU THEO KÊNH / LOẠI ĐƠN HÀNG',
      subtitle: phuDeChung,
      columns: [
        C('STT', 'stt', 8, { align: 'center' }),
        C('Kênh / Loại đơn hàng', 'ten', 26),
        C('Số đơn hoàn thành', 'so', 20, { number: true }),
        C('Doanh thu thực tế (₫)', 'v', 24, { money: true }),
        C('Giá trị TB / đơn (₫)', 'tb', 22, { money: true }),
        C('Tỷ trọng DT (%)', 'pct', 18, { align: 'right' }),
      ],
      rows: theoLoai.value.map((l, idx) => ({
        stt: idx + 1,
        ten: l.ten,
        so: Number(l.so) || 0,
        v: Number(l.v) || 0,
        tb: l.so > 0 ? Math.round(l.v / l.so) : 0,
        pct: pct(l.pct),
      })),
      totalRow: {
        stt: '',
        ten: 'TỔNG CỘNG',
        so: tongDonLoai,
        v: tongDtLoai,
        tb: tongDonLoai > 0 ? Math.round(tongDtLoai / tongDonLoai) : 0,
        pct: tongDtLoai > 0 ? '100%' : '0%',
      },
    },
    {
      sheetName: 'Sản phẩm bán chạy',
      title: 'V. BẢNG XẾP HẠNG SẢN PHẨM BÁN CHẠY TRONG KỲ',
      subtitle: phuDeChung,
      columns: [
        C('Hạng', 'hang', 8, { align: 'center' }),
        C('Mã SP', 'maSanPham', 14, { align: 'center' }),
        C('Tên sản phẩm', 'tenSanPham', 38),
        C('Thương hiệu', 'thuongHieu', 20),
        C('Phân loại bán chạy nhất', 'phanLoaiBanChay', 26),
        C('Số lượng bán', 'soLuong', 16, { number: true }),
        C('Số đơn hàng', 'soDon', 16, { number: true }),
        C('Doanh thu (₫)', 'doanhThu', 24, { money: true }),
        C('Tỷ trọng DT (%)', 'tyTrong', 18, { align: 'right' }),
      ],
      rows: banChay.value.map((p, idx) => ({
        hang: idx + 1,
        maSanPham: p.maSanPham || '—',
        tenSanPham: p.tenSanPham,
        thuongHieu: p.thuongHieu || '—',
        phanLoaiBanChay: p.phanLoaiBanChay || '—',
        soLuong: Number(p.soLuong) || 0,
        soDon: Number(p.soDon) || 0,
        doanhThu: Number(p.doanhThu) || 0,
        tyTrong: pct(phanTram(p.doanhThu, tongDtBanChay)),
      })),
      totalRow: {
        hang: '',
        maSanPham: '',
        tenSanPham: 'TỔNG CỘNG TOP SẢN PHẨM',
        thuongHieu: '',
        phanLoaiBanChay: '',
        soLuong: tongSlBanChay,
        soDon: tongDonBanChay,
        doanhThu: tongDtBanChay,
        tyTrong: tongDtBanChay > 0 ? '100%' : '0%',
      },
    },
    {
      sheetName: 'Sắp hết hàng',
      title: 'VI. DANH SÁCH BIẾN THỂ SẮP HẾT HÀNG / CẦN NHẬP THÊM',
      subtitle: phuDeChung,
      columns: [
        C('STT', 'stt', 8, { align: 'center' }),
        C('Mã biến thể (SPCT)', 'ma', 22, { align: 'center' }),
        C('Tên sản phẩm', 'tenSanPham', 38),
        C('Thương hiệu', 'thuongHieu', 20),
        C('Phân loại (Màu / Size)', 'phanLoai', 26),
        C('Tồn kho hiện tại', 'tonKho', 18, { number: true }),
        C('Mức cảnh báo', 'mucDo', 22, { align: 'center' }),
        C('Khuyến nghị', 'khuyenNghi', 34),
      ],
      rows: sapHet.value.map((s, idx) => {
        const ton = Number(s.tonKho) || 0
        return {
          stt: idx + 1,
          ma: s.ma || '—',
          tenSanPham: s.tenSanPham,
          thuongHieu: s.thuongHieu || mapThuongHieuTheoSp.value.get(s.idSanPham) || '—',
          phanLoai: s.phanLoai || '—',
          tonKho: ton,
          mucDo: ton <= 0 ? 'Hết hàng (0)' : ton <= 2 ? 'Nguy kịch (1-2)' : 'Sắp hết hàng',
          khuyenNghi: ton <= 0 ? 'Nhập bổ sung ngay lập tức' : 'Lên kế hoạch nhập hàng trong tuần',
        }
      }),
      totalRow: {
        stt: '',
        ma: '',
        tenSanPham: `TỔNG CỘNG (${sapHet.value.length} biến thể cần nhập)`,
        thuongHieu: '',
        phanLoai: '',
        tonKho: tongTonSapHet,
        mucDo: `Hết hàng: ${soHetHangHien}`,
        khuyenNghi: '',
      },
    },
    {
      sheetName: 'Nhân viên',
      title: 'VII. XẾP HẠNG HIỆU SUẤT BÁN HÀNG CỦA NHÂN VIÊN',
      subtitle: phuDeChung,
      columns: [
        C('Hạng', 'hang', 8, { align: 'center' }),
        C('Nhân viên phụ trách', 'ten', 32),
        C('Số đơn hoàn thành', 'so', 20, { number: true }),
        C('Doanh thu thực tế (₫)', 'v', 24, { money: true }),
        C('Giá trị TB / đơn (₫)', 'tb', 22, { money: true }),
        C('Tỷ trọng DT (%)', 'tyTrong', 18, { align: 'right' }),
      ],
      rows: topNhanVien.value.map((nv, idx) => ({
        hang: idx + 1,
        ten: nv.ten,
        so: Number(nv.so) || 0,
        v: Number(nv.v) || 0,
        tb: nv.so > 0 ? Math.round(nv.v / nv.so) : 0,
        tyTrong: pct(phanTram(nv.v, tongDtNv)),
      })),
      totalRow: {
        hang: '',
        ten: 'TỔNG CỘNG',
        so: tongDonNv,
        v: tongDtNv,
        tb: tongDonNv > 0 ? Math.round(tongDtNv / tongDonNv) : 0,
        tyTrong: tongDtNv > 0 ? '100%' : '0%',
      },
    },
    {
      sheetName: 'Khách hàng',
      title: 'VIII. TOP KHÁCH HÀNG CHI TIÊU NHIỀU NHẤT TRONG KỲ',
      subtitle: phuDeChung,
      columns: [
        C('Hạng', 'hang', 8, { align: 'center' }),
        C('Khách hàng', 'ten', 32),
        C('Số đơn hoàn thành', 'so', 20, { number: true }),
        C('Tổng chi tiêu (₫)', 'v', 24, { money: true }),
        C('Giá trị TB / đơn (₫)', 'tb', 22, { money: true }),
        C('Tỷ trọng (%)', 'tyTrong', 18, { align: 'right' }),
      ],
      rows: topKhach.value.map((kh, idx) => ({
        hang: idx + 1,
        ten: kh.ten,
        so: Number(kh.so) || 0,
        v: Number(kh.v) || 0,
        tb: kh.so > 0 ? Math.round(kh.v / kh.so) : 0,
        tyTrong: pct(phanTram(kh.v, tongDtKh)),
      })),
      totalRow: {
        hang: '',
        ten: 'TỔNG CỘNG',
        so: tongDonKh,
        v: tongDtKh,
        tb: tongDonKh > 0 ? Math.round(tongDtKh / tongDonKh) : 0,
        tyTrong: tongDtKh > 0 ? '100%' : '0%',
      },
    },
  ]

  const ten = kq.value.tu || kq.value.den ? `${kq.value.tu || 'dau'}_${kq.value.den || homNay.value}` : 'tat-ca'
  exportExcel({
    filename: `thong-ke_${ten}.xlsx`,
    report: {
      brand: 'HỆ THỐNG CỬA HÀNG GIÀY THỂ THAO FOOTSTYLE — BÁO CÁO QUẢN TRỊ',
      subtitle: phuDeChung,
    },
    sheets,
  })
  toast.success('Đã xuất file Excel thống kê đầy đủ.')
}
const mauTyLe = (v) => (v === null ? '' : v >= 90 ? 'tk-tot' : v >= 70 ? 'tk-vua' : 'tk-xau')
</script>

<template>
  <div class="tk-page">
    <!-- Bộ lọc thống kê -->
    <section class="ad-card tk-filter-card">
      <div class="tk-filter-head">
        <div class="d-flex align-items-center gap-3">
          <span class="ad-icon-box tk-head-ico" aria-hidden="true">
            <i class="bi bi-bar-chart-line-fill"></i>
          </span>
          <div>
            <h2 class="ad-card-title m-0">Tổng quan cửa hàng</h2>
            <p class="tk-status-line mb-0 mt-1" data-test="tk-mo-ta">
              Khoảng thời gian: <strong>{{ moTaKhoang }}</strong>
              <span v-if="tenChiNhanhChon"> · Chi nhánh: <strong>{{ tenChiNhanhChon }}</strong></span>
              <span v-if="thuongHieuChon"> · Thương hiệu: <strong>{{ thuongHieuChon }}</strong></span>
              <span v-if="tuKhoaSp"> · Từ khóa: <strong>"{{ tuKhoaSp }}"</strong></span>
            </p>
          </div>
        </div>

        <div class="tk-filter-actions">
          <button type="button" class="ad-btn tk-action-btn" data-test="tk-xuat-excel" :disabled="loading" @click="xuatExcel">
            <i class="bi bi-file-earmark-excel text-success" aria-hidden="true"></i> Xuất Excel
          </button>
          <RouterLink to="/thong-ke/so-sanh" class="ad-btn ad-btn-primary tk-action-btn text-decoration-none" data-test="tk-so-sanh">
            <i class="bi bi-bar-chart-line" aria-hidden="true"></i> So sánh
          </RouterLink>
        </div>
      </div>

      <div class="tk-pill-row">
        <span class="tk-pill-label">Mốc nhanh</span>
        <div class="tk-pill-bar" role="group" aria-label="Khoảng thời gian">
          <button
            v-for="m in NUT_MOC_NHANH"
            :key="m.ma"
            type="button"
            class="tk-pill-btn"
            :class="{ 'is-active': mocChon === m.ma }"
            :aria-pressed="mocChon === m.ma"
            @click="chonMoc(m)"
          >
            {{ m.nhan }}
          </button>
        </div>
      </div>

      <!-- Hàng điều khiển lọc chi tiết -->
      <div class="tk-filter-grid" data-test="tk-tu-chon">
        <div class="tk-field">
          <label for="tk-tu" class="ad-label">Từ ngày</label>
          <DateInput
            id="tk-tu"
            :model-value="tuChon"
            class="form-control ad-control"
            :max="denChon || homNay"
            @update:model-value="capNhatTuNgay"
          />
        </div>

        <div class="tk-field">
          <label for="tk-den" class="ad-label">Đến ngày</label>
          <DateInput
            id="tk-den"
            :model-value="denChon"
            class="form-control ad-control"
            :min="tuChon"
            :max="homNay"
            @update:model-value="capNhatDenNgay"
          />
        </div>

        <div class="tk-field">
          <label for="tk-don-vi" class="ad-label">Thống kê</label>
          <select id="tk-don-vi" v-model="donViChon" class="form-select ad-control" data-test="tk-don-vi">
            <option value="">Theo {{ bieuDo.donVi }} (Tự động)</option>
            <option value="ngày">Theo ngày</option>
            <option value="tuần">Theo tuần</option>
            <option value="tháng">Theo tháng</option>
          </select>
        </div>

        <div v-if="theoChiNhanh.length > 1" class="tk-field">
          <label for="tk-chi-nhanh" class="ad-label">Chi nhánh</label>
          <select id="tk-chi-nhanh" v-model="idChiNhanh" class="form-select ad-control">
            <option value="">Tất cả chi nhánh</option>
            <option v-for="c in theoChiNhanh" :key="c.id" :value="c.id">{{ c.ten }}</option>
          </select>
        </div>

        <div class="tk-field">
          <label for="tk-thuong-hieu" class="ad-label">Thương hiệu</label>
          <select id="tk-thuong-hieu" v-model="thuongHieuChon" class="form-select ad-control" data-test="tk-loc-thuong-hieu">
            <option value="">Tất cả thương hiệu</option>
            <option v-for="th in dsThuongHieu" :key="th" :value="th">{{ th }}</option>
          </select>
        </div>

        <div class="tk-field tk-field-search">
          <label for="tk-tim-sp" class="ad-label">Tìm sản phẩm</label>
          <div class="d-flex align-items-center gap-2">
            <div class="ad-affix flex-grow-1">
              <i class="bi bi-search" aria-hidden="true"></i>
              <input
                id="tk-tim-sp"
                v-model="tuKhoaSp"
                type="search"
                class="form-control ad-control"
                placeholder="Mã hoặc tên sản phẩm..."
                data-test="tk-tim-sp"
              />
            </div>
            <button type="button" class="ad-btn tk-reset-btn" data-test="tk-dat-lai" @click="datLaiBoLoc">
              <i class="bi bi-arrow-counterclockwise" aria-hidden="true"></i> Đặt lại
            </button>
          </div>
        </div>
      </div>

      <div
        v-if="canhBaoNgay"
        class="tk-date-alert mt-3"
        :class="canhBaoNgay.loai === 'loi' ? 'is-danger' : 'is-warn'"
        role="status"
        data-test="tk-canh-bao-ngay"
      >
        <span>{{ canhBaoNgay.text }}</span>
        <button
          v-if="canhBaoNgay.loai === 'daoNguoc' || canhBaoNgay.loai === 'tuongLai' || canhBaoNgay.loai === 'quaXa'"
          type="button"
          class="btn btn-sm btn-warning ms-auto"
          data-test="tk-chuan-hoa-ngay"
          @click="chuanHoaKhoangNgay"
        >
          Chuẩn hóa ngày
        </button>
      </div>
    </section>

    <!-- 4 chỉ số tổng quan -->
    <div class="row g-3">
      <div v-for="k in kpi" :key="k.label" class="col-12 col-sm-6 col-xl-3">
        <component
          :is="k.dsDon || k.chiTietDt ? 'button' : 'section'"
          :type="k.dsDon || k.chiTietDt ? 'button' : undefined"
          class="ad-card tk-kpi-card h-100 mb-0"
          :class="[`is-${k.tone}`, { 'tk-kpi-bam': k.dsDon || k.chiTietDt }]"
          data-test="tk-kpi"
          :data-ds-don="k.dsDon"
          :data-chi-tiet-dt="k.chiTietDt"
          :title="k.dsDon ? `Xem danh sách ${k.label.toLowerCase()}` : k.chiTietDt ? 'Xem doanh thu tiền mặt và chuyển khoản' : undefined"
          @click="bamTheKpi(k)"
        >
          <div class="tk-kpi-top">
            <span class="tk-kpi-label">{{ k.label }}</span>
            <span class="tk-kpi-ico" :class="`is-${k.tone}`" aria-hidden="true">
              <i :class="['bi', k.icon]"></i>
            </span>
          </div>
          <div class="tk-kpi-value">{{ loading ? '…' : k.value }}</div>
        </component>
      </div>
    </div>

    <!-- Doanh thu từng chi nhánh: chỉ hiện khi cửa hàng có từ hai chi nhánh -->
    <section v-if="theoChiNhanh.length > 1" class="ad-card tk-section-card mb-0" data-test="tk-theo-chi-nhanh">
      <h3 class="tk-sec-title">Doanh thu theo chi nhánh</h3>
      <p v-if="khoangGd3.catBot" class="tk-sec-sub">Tính trong 1 năm gần nhất.</p>
      <div v-for="c in theoChiNhanh" :key="c.id" class="mb-3">
        <div class="d-flex justify-content-between small mb-1">
          <span class="fw-medium">{{ c.ten }} <small class="text-muted">({{ c.soDon }} đơn)</small></span><span>{{ formatMoney(c.doanhThu) }} · {{ pct(c.pct) }}</span>
        </div>
        <div class="progress tk-progress"><div class="progress-bar" :style="{ width: c.pct + '%' }"></div></div>
      </div>
    </section>

    <!-- Bấm thẻ "Doanh thu thực tế": xem phân tách doanh thu Tiền mặt (gồm COD) & Doanh thu Chuyển khoản -->
    <BaseModal v-if="doanhThuMo" :title="`Doanh thu thực tế (${moTaKhoang})`" size="lg" @close="doanhThuMo = false">
      <div class="row g-3" data-test="tk-pt-tong-quan">
        <div class="col-12 col-md-6">
          <section class="ad-card tk-kpi-sub-card is-tien-mat h-100 mb-0">
            <div class="tk-sub-head">
              <div class="d-flex align-items-center gap-2">
                <span class="tk-kpi-sub-icon is-tien-mat" aria-hidden="true"><i class="bi bi-cash-stack"></i></span>
                <span class="tk-kpi-sub-label">Doanh thu tiền mặt</span>
              </div>
              <span v-if="tongTienPt > 0" class="tk-sub-badge is-tien-mat">{{ pctGon(tyLeTienMat) }}</span>
            </div>
            <div class="tk-kpi-sub-val is-tien-mat">{{ dangTaiGd3 ? '…' : formatMoney(tongTienMat) }}</div>
            <div class="tk-sub-track" aria-hidden="true">
              <span class="tk-sub-fill is-tien-mat" :style="{ width: Math.min(100, Math.max(0, tyLeTienMat)) + '%' }"></span>
            </div>
            <div class="tk-kpi-sub-desc">
              <template v-if="tongSoDonTienMat">
                {{ tongSoDonTienMat }} đơn thanh toán tiền mặt<template v-if="tongSoDonCod > 0"> (gồm {{ tongSoDonCod }} đơn COD)</template>
              </template>
              <template v-else>Chưa có đơn tiền mặt</template>
            </div>
          </section>
        </div>

        <div class="col-12 col-md-6">
          <section class="ad-card tk-kpi-sub-card is-chuyen-khoan h-100 mb-0">
            <div class="tk-sub-head">
              <div class="d-flex align-items-center gap-2">
                <span class="tk-kpi-sub-icon is-chuyen-khoan" aria-hidden="true"><i class="bi bi-credit-card-2-front-fill"></i></span>
                <span class="tk-kpi-sub-label">Doanh thu chuyển khoản</span>
              </div>
              <span v-if="tongTienPt > 0" class="tk-sub-badge is-chuyen-khoan">{{ pctGon(tyLeChuyenKhoan) }}</span>
            </div>
            <div class="tk-kpi-sub-val is-chuyen-khoan">{{ dangTaiGd3 ? '…' : formatMoney(tongChuyenKhoan) }}</div>
            <div class="tk-sub-track" aria-hidden="true">
              <span class="tk-sub-fill is-chuyen-khoan" :style="{ width: Math.min(100, Math.max(0, tyLeChuyenKhoan)) + '%' }"></span>
            </div>
            <div class="tk-kpi-sub-desc">
              <template v-if="tongSoDonChuyenKhoan">
                {{ tongSoDonChuyenKhoan }} đơn thanh toán chuyển khoản<template v-if="tongSoDonVnPay > 0"> (gồm {{ tongSoDonVnPay }} đơn VNPay)</template>
              </template>
              <template v-else>Chưa có đơn chuyển khoản</template>
            </div>
          </section>
        </div>
      </div>

      <div v-if="theoPt.length > 2" class="ad-table-wrap tk-table-wrap mt-3">
        <div class="ad-table-scroll">
          <table class="ad-table tk-table mb-0" data-test="tk-dt-pt-bang">
            <thead>
              <tr>
                <th>Phương thức thanh toán</th>
                <th class="text-center">Số đơn</th>
                <th class="text-end">Tỷ trọng</th>
                <th class="text-end">Số tiền</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in theoPt" :key="p.ten">
                <td class="fw-semibold text-dark">
                  <i :class="layIconPhuongThuc(p)" class="me-2" aria-hidden="true"></i>{{ p.ten }}
                </td>
                <td class="text-center tk-num">{{ p.soDon }}</td>
                <td class="text-end tk-num text-muted">{{ pctGon(p.pct) }}</td>
                <td class="text-end fw-semibold text-dark tk-num">{{ formatMoney(p.soTien) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <p v-if="khoangGd3.catBot" class="text-muted small mt-2 mb-0">
        Số liệu theo phương thức tính trong 1 năm gần nhất ({{ formatDate(khoangGd3.tuNgay) }} – {{ formatDate(khoangGd3.denNgay) }}).
      </p>

      <template #footer>
        <span class="me-auto text-muted small">
          Tổng doanh thu thực tế: <strong class="text-dark">{{ formatMoney(tk.doanhThu) }}</strong> ({{ tk.hoanThanh }} đơn hoàn thành)
          <template v-if="khoangGd3.catBot && !dangTaiGd3 && tongTienPt !== tk.doanhThu">
            · 1 năm gần nhất theo phương thức: <strong class="text-dark">{{ formatMoney(tongTienPt) }}</strong>
          </template>
        </span>
        <button type="button" class="ad-btn" @click="doanhThuMo = false">Đóng</button>
      </template>
    </BaseModal>
    <!-- Bấm thẻ đơn: danh sách đơn trong khoảng đang xem, lọc đơn online / đơn tại quầy -->
    <BaseModal v-if="dsDonMo" :title="`${DS_DON[dsDonMo].tieuDe} (${moTaKhoang})`" size="xl" @close="dsDonMo = ''">
      <div class="tk-ds-loc mb-3" role="tablist" aria-label="Lọc loại đơn">
        <button
          v-for="l in LOAI_DON_LOC"
          :key="l.ma"
          type="button"
          class="ad-btn ad-btn-sm"
          :class="{ 'ad-btn-primary': loaiDonLoc === l.ma }"
          role="tab"
          :aria-selected="loaiDonLoc === l.ma"
          :data-loai-don="l.ma || 'tat-ca'"
          @click="loaiDonLoc = l.ma"
        >
          {{ l.nhan }} ({{ demLoaiDon(l.ma) }})
        </button>
      </div>
      <div class="ad-table-wrap">
        <div class="ad-table-scroll">
          <table class="ad-table" data-test="tk-ds-don">
            <thead>
              <tr>
                <th class="ad-col-stt">STT</th>
                <th>Mã hóa đơn</th>
                <th>Ngày tạo</th>
                <th>Khách hàng</th>
                <th>Loại đơn</th>
                <th class="text-end">{{ dsDonMo === 'hoanThanh' ? 'Doanh thu' : 'Tổng tiền' }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="!donHienThi.length">
                <td colspan="6"><div class="ad-empty"><i class="bi bi-inbox" aria-hidden="true"></i><span>Không có đơn nào</span></div></td>
              </tr>
              <tr v-for="(h, i) in donHienThi" :key="h.id">
                <td class="ad-col-stt">{{ i + 1 }}</td>
                <td class="ad-nowrap"><RouterLink :to="`/hoa-don/${h.id}`" class="ad-code">{{ h.maHoaDon }}</RouterLink></td>
                <td class="ad-nowrap">{{ formatNgayGio(h.ngayTao) }}</td>
                <td>{{ h.tenKhachHang || 'Khách lẻ' }}</td>
                <td class="ad-nowrap">
                  <span class="ad-pill" :class="h.loaiDon === 'Trực tuyến' || h.loaiDon === 'Online' ? 'ad-pill-blue' : 'ad-pill-gray'">{{ h.loaiDon === 'Trực tuyến' || h.loaiDon === 'Online' ? 'Online' : h.loaiDon || '—' }}</span>
                </td>
                <td class="text-end ad-nowrap fw-semibold">
                  {{ formatMoney(giaTriDon(h)) }}
                  <small v-if="dsDonMo === 'hoanThanh' && Number(h.tongTien ?? 0) > giaTriDon(h)" class="d-block text-muted fw-normal">
                    Khách trả: {{ formatMoney(h.tongTien) }}
                  </small>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <template #footer>
        <span class="me-auto text-muted small">
          {{ donHienThi.length }} đơn · Tổng {{ dsDonMo === 'hoanThanh' ? 'doanh thu' : 'tiền' }} {{ formatMoney(tongTienDonHienThi) }}
        </span>
        <button type="button" class="ad-btn" @click="dsDonMo = ''">Đóng</button>
      </template>
    </BaseModal>

    <div class="row g-3">
      <!-- Biểu đồ doanh thu -->
      <div class="col-12 col-xl-8">
        <section class="ad-card tk-section-card h-100 mb-0">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Doanh thu theo {{ bieuDo.donVi }}</h3>
            <button
              v-if="coCotTrong"
              type="button"
              class="ad-btn ad-btn-sm tk-toggle-btn"
              data-test="tk-che-do-cot"
              @click="chiHienCoDt = !chiHienCoDt"
            >
              {{ chiHienCoDt ? `Tất cả ${bieuDo.donVi} (${tatCaCot.length})` : `Chỉ ${bieuDo.donVi} có DT (${cotCoDoanhThu.length})` }}
            </button>
          </div>

          <div v-if="!coDoanhThu && !loading" class="ad-empty my-3">Chưa có đơn hoàn thành trong khoảng này.</div>
          <div v-else class="tk-chart-wrap" @mouseleave="hoverCotIdx = null">
            <svg :viewBox="`0 0 ${W} ${H}`" class="w-100 tk-chart-svg" role="img" :aria-label="`Biểu đồ cột doanh thu theo ${bieuDo.donVi}`">
              <defs>
                <linearGradient id="tkBarGrad" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#3b82f6" />
                  <stop offset="100%" stop-color="#0977ec" />
                </linearGradient>
                <linearGradient id="tkBarHoverGrad" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#2563eb" />
                  <stop offset="100%" stop-color="#075fc0" />
                </linearGradient>
              </defs>
              <g v-for="t in ticks" :key="t.y">
                <line
                  :x1="PAD.l"
                  :x2="W - PAD.r"
                  :y1="t.y"
                  :y2="t.y"
                  :stroke="t.t === 0 ? '#cbd5e1' : '#e2e8f0'"
                  :stroke-width="t.t === 0 ? 1.5 : 1"
                  :stroke-dasharray="t.t === 0 ? undefined : '4 4'"
                />
                <text :x="PAD.l - 10" :y="t.y + 4" text-anchor="end" font-size="11" fill="#64748b">{{ t.nhan }}</text>
              </g>
              <g
                v-for="(d, i) in cot"
                :key="d.k"
                class="tk-bar-group"
                @mouseenter="hoverCotIdx = i"
              >
                <rect
                  class="tk-bar-rect"
                  :x="PAD.l + i * rongCot + (rongCot - rongThanh) / 2"
                  :y="H - PAD.b - cao(d.v)"
                  :width="rongThanh"
                  :height="cao(d.v)"
                  rx="6"
                  :fill="hoverCotIdx === i ? 'url(#tkBarHoverGrad)' : 'url(#tkBarGrad)'"
                >
                  <title>{{ d.nhan }}: {{ formatMoney(d.v) }} ({{ d.so }} đơn)</title>
                </rect>
                <text
                  v-if="nhanGiaTri[i]"
                  :x="PAD.l + i * rongCot + rongCot / 2"
                  :y="nhanGiaTri[i].y"
                  text-anchor="middle"
                  :font-size="cot.length <= 8 ? 11 : 10"
                  font-weight="600"
                  :fill="hoverCotIdx === i ? '#075fc0' : '#0977ec'"
                >{{ nhanGiaTri[i].text }}</text>
                <text
                  v-if="nhanTruc[i]"
                  :x="PAD.l + i * rongCot + rongCot / 2"
                  :y="H - (cot.length <= 14 ? 22 : 12)"
                  text-anchor="middle"
                  :font-size="cot.length > 20 ? 10 : 11"
                  :fill="d.v > 0 ? '#0f172a' : '#64748b'"
                  :font-weight="d.v > 0 ? 600 : 400"
                >{{ nhanTruc[i] }}</text>
                <text
                  v-if="nhanTruc[i] && cot.length <= 14 && d.so > 0"
                  :x="PAD.l + i * rongCot + rongCot / 2"
                  :y="H - 7"
                  text-anchor="middle"
                  font-size="10"
                  fill="#64748b"
                >{{ d.so }} đơn</text>
              </g>
            </svg>
            <div
              v-if="cotHover"
              class="tk-chart-tooltip"
              :style="{ left: `${Math.min(Math.max((cotHover.cx / W) * 100, 14), 86)}%` }"
            >
              <div class="tk-tt-head">{{ cotHover.nhan }}</div>
              <div class="tk-tt-row">
                <span>Doanh thu</span>
                <strong>{{ formatMoney(cotHover.v) }}</strong>
              </div>
              <div class="tk-tt-row">
                <span>Đơn hoàn thành</span>
                <strong>{{ cotHover.so }} đơn</strong>
              </div>
            </div>
          </div>
        </section>
      </div>

      <!-- Cơ cấu trạng thái đơn hàng -->
      <div class="col-12 col-xl-4">
        <section class="ad-card tk-section-card h-100 mb-0">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Cơ cấu trạng thái đơn hàng</h3>
            <span class="tk-sec-badge">{{ trongKhoang.length }} đơn</span>
          </div>

          <div class="d-flex justify-content-center my-3">
            <div class="ad-donut" :style="{ background: donut }" role="img" aria-label="Biểu đồ vòng trạng thái đơn">
              <span>{{ trongKhoang.length }}<small>tổng đơn</small></span>
            </div>
          </div>
          <ul class="list-unstyled m-0 small tk-status-list">
            <li v-for="t in cauTrucTT" :key="t.label" class="tk-status-item">
              <span class="ad-dot" :style="{ background: t.color }"></span>
              <span class="tk-status-name">{{ t.label }}</span>
              <div class="tk-mini-bar">
                <span :style="{ width: t.pct + '%', background: t.color }"></span>
              </div>
              <span class="fw-semibold text-dark tk-num">{{ t.so }}</span>
              <span class="tk-pct tk-num">{{ pct(t.pct) }}</span>
            </li>
          </ul>
        </section>
      </div>

      <!-- Thông báo lỗi / giới hạn 1 năm -->
      <div v-if="loiGd3" class="col-12"><div class="alert alert-warning small mb-0" role="alert" data-test="tk-loi-gd3">{{ loiGd3 }}</div></div>
      <div v-if="khoangGd3.catBot" class="col-12"><p class="text-muted small mb-0">Các mục bên dưới tính trong 1 năm gần nhất ({{ formatDate(khoangGd3.tuNgay) }} – {{ formatDate(khoangGd3.denNgay) }}).</p></div>

      <!-- Bảng Sản phẩm bán chạy -->
      <div class="col-12 col-xl-7">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-ban-chay">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Sản phẩm bán chạy</h3>
            <span v-if="banChay.length" class="tk-sec-badge">{{ banChay.length }} sản phẩm</span>
          </div>

          <div v-if="dangTaiGd3" class="ad-empty">Đang tải…</div>
          <div v-else-if="!banChay.length" class="ad-empty">
            {{ thuongHieuChon || tuKhoaSp ? 'Không có sản phẩm bán chạy nào khớp bộ lọc.' : 'Chưa bán được sản phẩm nào trong khoảng này.' }}
          </div>
          <div v-else class="ad-table-wrap tk-table-wrap">
            <div class="ad-table-scroll">
              <table class="ad-table tk-table">
                <thead>
                  <tr>
                    <th style="width: 52px" class="text-center">#</th>
                    <th>Sản phẩm</th>
                    <th>Phân loại bán chạy</th>
                    <th class="text-center" style="width: 100px">Số lượng</th>
                    <th class="text-end" style="width: 145px">Doanh thu</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(p, i) in banChay" :key="p.idSanPham">
                    <td class="text-center">
                      <span class="tk-hang tk-hang-sm" :class="i < 3 ? `is-top-${i + 1}` : ''">{{ i + 1 }}</span>
                    </td>
                    <td>
                      <div class="fw-semibold text-dark">{{ p.tenSanPham }}</div>
                      <small class="text-muted d-block">
                        {{ p.maSanPham }}<template v-if="p.thuongHieu"> · {{ p.thuongHieu }}</template> · {{ p.soDon }} đơn
                      </small>
                    </td>
                    <td>
                      <span v-if="p.phanLoaiBanChay" class="tk-variant-pill">{{ p.phanLoaiBanChay }}</span>
                      <span v-else class="text-muted small">—</span>
                    </td>
                    <td class="text-center fw-semibold tk-num">{{ p.soLuong }}</td>
                    <td class="text-end ad-nowrap fw-semibold text-dark tk-num">{{ formatMoney(p.doanhThu) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>
      </div>

      <!-- Bảng Sắp hết hàng -->
      <div class="col-12 col-xl-5">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-sap-het">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Sắp hết hàng</h3>
            <span v-if="!dangTaiGd3" class="tk-sec-badge">
              {{ thuongHieuChon || tuKhoaSp ? sapHet.length : (gd3.soSapHet ?? 0) }} phân loại còn ≤ {{ gd3.nguongSapHet ?? 5 }}
              <template v-if="thuongHieuChon || tuKhoaSp ? sapHet.filter((x) => x.tonKho <= 0).length : gd3.soHetHang">
                · <b class="text-danger">{{ thuongHieuChon || tuKhoaSp ? sapHet.filter((x) => x.tonKho <= 0).length : gd3.soHetHang }} hết hàng</b>
              </template>
            </span>
          </div>

          <div v-if="dangTaiGd3" class="ad-empty">Đang tải…</div>
          <div v-else-if="!sapHet.length" class="ad-empty">
            {{ thuongHieuChon || tuKhoaSp ? 'Không có sản phẩm sắp hết nào khớp bộ lọc.' : 'Không có sản phẩm nào sắp hết.' }}
          </div>
          <ul v-else class="list-unstyled m-0 tk-sap-het">
            <li v-for="c in sapHet" :key="c.id">
              <span class="tk-ten">
                <RouterLink :to="`/san-pham/${c.idSanPham}/sua`" class="tk-sp-link">{{ c.tenSanPham }}</RouterLink>
                <small class="text-muted d-block">{{ c.ma }}<template v-if="c.phanLoai"> · {{ c.phanLoai }}</template></small>
              </span>
              <span class="ad-pill flex-shrink-0" :class="c.tonKho <= 0 ? 'ad-pill-red' : c.tonKho <= 2 ? 'ad-pill-orange' : 'ad-pill-amber'">
                {{ c.tonKho <= 0 ? 'Hết hàng' : `Còn ${c.tonKho}` }}
              </span>
            </li>
          </ul>
        </section>
      </div>

      <!-- Doanh thu theo loại đơn. Doanh thu theo phương thức thanh toán chỉ còn một chỗ: bấm thẻ "Doanh thu thực tế" ở trên để xem -->
      <div class="col-12">
        <section class="ad-card tk-section-card h-100 mb-0">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Doanh thu theo loại đơn</h3>
            <span v-if="tk.hoanThanh" class="tk-sec-badge">{{ tk.hoanThanh }} đơn</span>
          </div>
          <div v-if="!theoLoai.length" class="ad-empty">Chưa có dữ liệu.</div>
          <div v-else class="tk-pt-list">
            <div v-for="l in theoLoai" :key="l.ten" class="tk-loai-item">
              <div class="d-flex justify-content-between align-items-center small mb-2">
                <span class="fw-semibold text-dark">{{ l.ten }} <small class="text-muted fw-normal">({{ l.so }} đơn)</small></span>
                <span class="fw-semibold text-dark tk-num">{{ formatMoney(l.v) }} <small class="text-muted fw-normal">({{ pct(l.pct) }})</small></span>
              </div>
              <div class="progress tk-progress">
                <div class="progress-bar tk-progress-bar" :style="{ width: l.pct + '%' }"></div>
              </div>
            </div>
          </div>
        </section>
      </div>

      <!-- Nhân viên bán tốt nhất & Khách hàng mua nhiều nhất -->
      <div class="col-12 col-lg-6">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-top-nv">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Nhân viên bán tốt nhất</h3>
            <span v-if="topNhanVien.length" class="tk-sec-badge">Top {{ topNhanVien.length }}</span>
          </div>
          <div v-if="!topNhanVien.length" class="ad-empty">Chưa có dữ liệu.</div>
          <ol v-else class="list-unstyled m-0 tk-rank">
            <li v-for="(r, i) in topNhanVien" :key="r.ten">
              <span class="tk-hang" :class="i < 3 ? `is-top-${i + 1}` : ''">{{ i + 1 }}</span>
              <span class="tk-ten">
                <span class="fw-semibold text-dark">{{ r.ten }}</span>
                <small class="text-muted d-block">{{ r.so }} đơn hoàn thành</small>
              </span>
              <b class="tk-rank-money tk-num">{{ formatMoney(r.v) }}</b>
            </li>
          </ol>
        </section>
      </div>

      <div class="col-12 col-lg-6">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-top-kh">
          <div class="tk-sec-head">
            <h3 class="tk-sec-title m-0">Khách hàng mua nhiều nhất</h3>
            <span v-if="topKhach.length" class="tk-sec-badge">Top {{ topKhach.length }}</span>
          </div>
          <div v-if="!topKhach.length" class="ad-empty">Chưa có dữ liệu.</div>
          <ol v-else class="list-unstyled m-0 tk-rank">
            <li v-for="(r, i) in topKhach" :key="r.ten">
              <span class="tk-hang" :class="i < 3 ? `is-top-${i + 1}` : ''">{{ i + 1 }}</span>
              <span class="tk-ten">
                <span class="fw-semibold text-dark">{{ r.ten }}</span>
                <small class="text-muted d-block">{{ r.so }} đơn mua</small>
              </span>
              <b class="tk-rank-money tk-num">{{ formatMoney(r.v) }}</b>
            </li>
          </ol>
        </section>
      </div>
    </div>

    <!-- Ẩn ca làm việc / lịch làm việc khỏi giao diện chính -->
    <div class="d-none" aria-hidden="true">

      <div class="col-12 col-md-6 col-lg-4">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-theo-ca">
          <div class="tk-sec-head">
            <div class="d-flex align-items-center gap-2">
              <span class="tk-sec-ico is-sky"><i class="bi bi-calendar2-range-fill" aria-hidden="true"></i></span>
              <div>
                <h3 class="tk-sec-title m-0">Doanh thu theo ca làm việc</h3>
                <p class="tk-sec-sub m-0">Phân bổ doanh thu thực tế theo từng ca trong ngày</p>
              </div>
            </div>
          </div>
          <div v-if="!theoCa.length" class="ad-empty">{{ dangTaiGd3 ? 'Đang tải…' : 'Chưa có dữ liệu.' }}</div>
          <div v-for="c in theoCa" :key="c.tenCa" class="mb-3">
            <div class="d-flex justify-content-between small mb-1">
              <span class="fw-medium">{{ c.tenCa }}<small v-if="c.gio" class="text-muted"> ({{ c.gio }})</small></span><span>{{ formatMoney(c.doanhThu) }}</span>
            </div>
            <div class="progress tk-progress"><div class="progress-bar bg-info" :style="{ width: c.pct + '%' }"></div></div>
            <small class="text-muted">{{ c.soDon }} đơn</small>
          </div>
        </section>
      </div>

      <div class="col-12 col-md-6 col-lg-4">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-theo-gio">
          <div class="tk-sec-head">
            <div class="d-flex align-items-center gap-2">
              <span class="tk-sec-ico is-amber"><i class="bi bi-alarm-fill" aria-hidden="true"></i></span>
              <div>
                <h3 class="tk-sec-title m-0">Khung giờ đông khách</h3>
                <p class="tk-sec-sub m-0">{{ gioDongNhat && gioDongNhat.soDon > 0 ? `Đông nhất ${gioDongNhat.gio}h - ${gioDongNhat.gio + 1}h (${gioDongNhat.soDon} đơn)` : 'Số đơn hoàn thành theo giờ tạo đơn' }}</p>
              </div>
            </div>
          </div>
          <div class="tk-gio" role="img" aria-label="Biểu đồ số đơn theo giờ">
            <div v-for="g in theoGio" :key="g.gio" class="tk-gio-cot" :title="`${g.gio}h: ${g.soDon} đơn · ${formatMoney(g.doanhThu)}`">
              <span class="tk-gio-thanh" :style="{ height: Math.max(g.pct, g.soDon ? 4 : 0) + '%' }"></span>
              <small>{{ g.gio % 2 === 0 ? g.gio : '' }}</small>
            </div>
          </div>
        </section>
      </div>

      <div class="col-12 col-xl-8">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-chuyen-can">
          <div class="tk-sec-head">
            <div class="d-flex align-items-center gap-2">
              <span class="tk-sec-ico is-green"><i class="bi bi-person-check-fill" aria-hidden="true"></i></span>
              <div>
                <h3 class="tk-sec-title m-0">Chuyên cần theo lịch làm việc</h3>
                <p class="tk-sec-sub m-0">Theo dõi số ca làm, đi muộn và tỷ lệ đúng giờ</p>
              </div>
            </div>
            <RouterLink to="/lich-lam-viec" class="tk-ops-link"><i class="bi bi-calendar-week me-1" aria-hidden="true"></i>Xếp lịch</RouterLink>
          </div>
          <div v-if="dangTaiGd3" class="ad-empty">Đang tải…</div>
          <div v-else-if="!chuyenCan.length" class="ad-empty">Chưa có lịch làm việc / ca nào trong khoảng này.</div>
          <div v-else class="ad-table-wrap">
            <div class="ad-table-scroll">
              <table class="ad-table">
                <thead>
                  <tr>
                    <th>Nhân viên</th><th class="text-end">Ca theo lịch</th><th class="text-end">Đã làm</th><th class="text-end">Vắng</th>
                    <th class="text-end">Đi muộn</th><th class="text-end">Ngoài lịch</th><th class="text-end">Giờ làm</th><th class="text-end">Có mặt</th><th class="text-end">Đúng giờ</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="r in chuyenCan" :key="r.idNhanVien">
                    <td>{{ r.hoTen }}<small class="text-muted d-block">{{ r.maNhanVien }}</small></td>
                    <td class="text-end">{{ r.soCaLich }}<small v-if="r.soCaChuaToi" class="text-muted d-block">{{ r.soCaChuaToi }} chưa tới</small></td>
                    <td class="text-end">{{ r.soCaDaLam }}</td>
                    <td class="text-end" :class="{ 'text-danger fw-semibold': r.soCaVang }">{{ r.soCaVang }}</td>
                    <td class="text-end" :class="{ 'text-warning fw-semibold': r.soLanDiMuon }">{{ r.soLanDiMuon }}<small v-if="r.tongPhutMuon" class="text-muted d-block">{{ r.tongPhutMuon }} phút</small></td>
                    <td class="text-end">{{ r.soCaNgoaiLich }}</td>
                    <td class="text-end ad-nowrap">{{ gioLam(r.soPhutLam) }}</td>
                    <td class="text-end fw-semibold" :class="mauTyLe(tyLeCoMat(r))">{{ pctGon(tyLeCoMat(r)) }}</td>
                    <td class="text-end fw-semibold" :class="mauTyLe(tyLeDungGio(r))">{{ pctGon(tyLeDungGio(r)) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>
      </div>

      <div class="col-12 col-xl-4">
        <section class="ad-card tk-section-card h-100 mb-0" data-test="tk-giao-ca">
          <div class="tk-sec-head">
            <div class="d-flex align-items-center gap-2">
              <span class="tk-sec-ico is-indigo"><i class="bi bi-safe2-fill" aria-hidden="true"></i></span>
              <div>
                <h3 class="tk-sec-title m-0">Giao ca &amp; đối soát tiền mặt</h3>
                <p class="tk-sec-sub m-0">Kiểm soát tiền mặt bàn giao cuối ca</p>
              </div>
            </div>
            <RouterLink to="/giao-ca" class="tk-ops-link"><i class="bi bi-clock-history me-1" aria-hidden="true"></i>Lịch sử giao ca</RouterLink>
          </div>
          <div class="tk-gc-so">
            <div><span>Ca đã giao</span><b>{{ giaoCa.soCaDaGiao }}</b></div>
            <div><span>Ca lệch tiền</span><b :class="{ 'text-danger': giaoCa.soCaLech }">{{ giaoCa.soCaLech }}</b></div>
            <div><span>Tổng thiếu</span><b class="text-danger">{{ formatMoney(giaoCa.tongThieu || 0) }}</b></div>
            <div><span>Tổng thừa</span><b class="text-warning">{{ formatMoney(giaoCa.tongThua || 0) }}</b></div>
          </div>
          <div v-if="!(giaoCa.caLech || []).length" class="ad-empty mt-3">{{ dangTaiGd3 ? 'Đang tải…' : 'Không có ca nào lệch tiền. Tốt lắm!' }}</div>
          <ul v-else class="list-unstyled m-0 mt-3 tk-rank">
            <li v-for="g in giaoCa.caLech" :key="g.id">
              <span class="tk-ten">{{ g.maGiaoCa }} · {{ g.tenNhanVien }}<small class="text-muted d-block">{{ ngayHienThi(g.thoiGianKetCa) }}<template v-if="g.ghiChu"> · {{ g.ghiChu }}</template></small></span>
              <b :class="g.chenhLech < 0 ? 'text-danger' : 'text-warning'">{{ g.chenhLech > 0 ? '+' : '' }}{{ formatMoney(g.chenhLech) }}</b>
            </li>
          </ul>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tk-page {
  display: flex;
  flex-direction: column;
  gap: 1.05rem;
}

/* ----- Bộ lọc tổng quan ----- */
.tk-filter-card {
  padding: 1.15rem 1.35rem;
  border-radius: 18px;
  border: 1px solid #e6eaf0;
  box-shadow: 0 4px 18px rgba(15, 23, 42, 0.04);
}

.tk-filter-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.85rem;
  padding-bottom: 0.85rem;
  border-bottom: 1px solid #edf2f7;
}

.tk-head-ico {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  font-size: 1.1rem;
  border: 1px solid #d5e5fb;
}

.tk-status-line {
  font-size: 0.81rem;
  color: #64748b;
  line-height: 1.35;
}

.tk-status-line strong {
  color: var(--fs-text, #18242f);
  font-weight: 600;
}

.tk-filter-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}

.tk-action-btn {
  height: 38px;
  padding: 0 1rem;
  border-radius: 10px;
  font-size: 0.82rem;
  font-weight: 600;
  box-shadow: none;
}

.tk-action-btn.ad-btn-primary {
  box-shadow: 0 4px 12px rgba(9, 119, 236, 0.22);
}

.tk-pill-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.65rem;
  padding-top: 0.85rem;
}

.tk-pill-label {
  font-size: 0.78rem;
  font-weight: 600;
  color: #64748b;
  white-space: nowrap;
}

.tk-pill-bar {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.22rem;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
  padding: 0.2rem;
  border-radius: 10px;
}

.tk-pill-btn {
  border: 0;
  background: transparent;
  color: #475569;
  font-size: 0.8rem;
  font-weight: 600;
  padding: 0.3rem 0.78rem;
  border-radius: 7px;
  transition: background-color 0.15s ease, color 0.15s ease, box-shadow 0.15s ease;
  cursor: pointer;
}

.tk-pill-btn:hover:not(.is-active) {
  color: #0977ec;
  background: rgba(255, 255, 255, 0.7);
}

.tk-pill-btn.is-active {
  background: #ffffff;
  color: #0977ec;
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.08);
}

.tk-filter-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(135px, 1fr)) minmax(250px, 1.45fr);
  gap: 0.75rem;
  align-items: end;
  padding-top: 0.85rem;
}

.tk-filter-grid .ad-label {
  font-size: 0.78rem;
  font-weight: 600;
  color: #475569;
  margin-bottom: 0.3rem;
}

.tk-filter-grid .ad-control,
.tk-filter-grid :deep(.ad-control) {
  height: 38px;
  padding-top: 0.35rem;
  padding-bottom: 0.35rem;
  font-size: 0.84rem;
  border-radius: 10px;
  box-shadow: none;
}

.tk-filter-grid :deep(.di-btn) {
  height: 38px;
}

.tk-reset-btn {
  height: 38px;
  padding: 0 0.85rem;
  border-radius: 10px;
  font-size: 0.82rem;
  box-shadow: none;
  flex-shrink: 0;
}

@media (max-width: 1199px) {
  .tk-filter-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .tk-field-search {
    grid-column: 1 / -1;
  }
}

@media (max-width: 575px) {
  .tk-filter-grid {
    grid-template-columns: 1fr;
  }
}

/* ----- 4 thẻ KPI tổng quan ----- */
.tk-kpi-card {
  padding: 1rem 1.15rem;
  border-radius: 16px;
  border: 1px solid #e6eaf0;
  box-shadow: 0 4px 16px rgba(15, 23, 42, 0.04);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 0.5rem;
}

.tk-kpi-card.is-blue { border-top: 3px solid #0977ec; }
.tk-kpi-card.is-sky { border-top: 3px solid #0284c7; }
.tk-kpi-card.is-green { border-top: 3px solid #16a34a; }
.tk-kpi-card.is-rose { border-top: 3px solid #e11d48; }

.tk-kpi-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
}

.tk-kpi-label {
  font-size: 0.81rem;
  font-weight: 600;
  color: #64748b;
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  line-height: 1.3;
}

.tk-kpi-ico {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-grid;
  place-items: center;
  font-size: 1rem;
  flex: none;
}

.tk-kpi-ico.is-blue { background: #e7f1fd; color: #0977ec; }
.tk-kpi-ico.is-sky { background: #e0f2fe; color: #0284c7; }
.tk-kpi-ico.is-green { background: #dcfce7; color: #16a34a; }
.tk-kpi-ico.is-rose { background: #ffe4e6; color: #e11d48; }

.tk-kpi-value {
  font-size: 1.42rem;
  font-weight: 700;
  color: var(--fs-text, #18242f);
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.015em;
}

.tk-kpi-bam {
  width: 100%;
  text-align: left;
  cursor: pointer;
  transition: box-shadow 0.16s ease, transform 0.16s ease, border-color 0.16s ease;
}

.tk-kpi-bam:hover,
.tk-kpi-bam:focus-visible {
  border-color: rgba(9, 119, 236, 0.35);
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.08);
  transform: translateY(-2px);
}

.tk-kpi-bam.is-green:hover {
  border-color: #86efac;
  box-shadow: 0 10px 24px rgba(22, 163, 74, 0.12);
}

.tk-kpi-bam.is-rose:hover {
  border-color: #fda4af;
  box-shadow: 0 10px 24px rgba(225, 29, 72, 0.12);
}

.tk-ds-loc {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

/* ----- 2 thẻ tổng quan tiền mặt & chuyển khoản ----- */
.tk-kpi-sub-card {
  padding: 1rem 1.2rem;
  border-radius: 16px;
  background: #ffffff;
  border: 1px solid #e6eaf0;
  box-shadow: 0 4px 16px rgba(15, 23, 42, 0.04);
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  transition: box-shadow 0.18s ease, transform 0.18s ease;
}

.tk-kpi-sub-card:hover {
  box-shadow: 0 8px 22px rgba(15, 23, 42, 0.07);
}

.tk-kpi-sub-card.is-tien-mat {
  border-left: 4px solid #16a34a;
}

.tk-kpi-sub-card.is-chuyen-khoan {
  border-left: 4px solid #0977ec;
}

.tk-sub-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.tk-kpi-sub-icon {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  display: inline-grid;
  place-items: center;
  font-size: 0.95rem;
  flex: none;
}

.tk-kpi-sub-icon.is-tien-mat {
  background: #dcfce7;
  color: #15803d;
}

.tk-kpi-sub-icon.is-chuyen-khoan {
  background: #e7f1fd;
  color: #0977ec;
}

.tk-kpi-sub-label {
  font-size: 0.84rem;
  font-weight: 600;
  color: #334155;
}

.tk-sub-badge {
  font-size: 0.75rem;
  font-weight: 700;
  padding: 0.18rem 0.58rem;
  border-radius: 999px;
  font-variant-numeric: tabular-nums;
}

.tk-sub-badge.is-tien-mat {
  background: #dcfce7;
  color: #15803d;
}

.tk-sub-badge.is-chuyen-khoan {
  background: #e7f1fd;
  color: #075fc0;
}

.tk-kpi-sub-val {
  font-size: 1.38rem;
  font-weight: 700;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.015em;
}

.tk-kpi-sub-val.is-tien-mat {
  color: #15803d;
}

.tk-kpi-sub-val.is-chuyen-khoan {
  color: #0977ec;
}

.tk-sub-track {
  width: 100%;
  height: 6px;
  border-radius: 999px;
  background: #f1f5f9;
  overflow: hidden;
}

.tk-sub-fill {
  display: block;
  height: 100%;
  border-radius: 999px;
  transition: width 0.25s ease;
}

.tk-sub-fill.is-tien-mat {
  background: linear-gradient(90deg, #22c55e, #16a34a);
}

.tk-sub-fill.is-chuyen-khoan {
  background: linear-gradient(90deg, #3b82f6, #0977ec);
}

.tk-kpi-sub-desc {
  font-size: 0.78rem;
  color: #64748b;
}

/* ----- Thẻ nội dung & tiêu đề mục ----- */
.tk-section-card {
  padding: 1.15rem 1.3rem;
  border-radius: 16px;
  border: 1px solid #e6eaf0;
  box-shadow: 0 4px 16px rgba(15, 23, 42, 0.04);
}

.tk-sec-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.85rem;
  padding-bottom: 0.65rem;
  border-bottom: 1px solid #f1f5f9;
}

.tk-sec-title {
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--fs-text, #18242f);
}

.tk-sec-badge {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.2rem 0.62rem;
  border-radius: 999px;
  background: #f1f5f9;
  color: #475569;
  font-size: 0.76rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.tk-toggle-btn {
  height: 30px;
  padding: 0 0.72rem;
  font-size: 0.76rem;
  border-radius: 8px;
  box-shadow: none;
}

/* ----- Biểu đồ cột & tooltip ----- */
.tk-chart-wrap {
  position: relative;
}

.tk-chart-svg {
  display: block;
  max-height: 305px;
}

.tk-bar-group {
  cursor: pointer;
}

.tk-bar-rect {
  transition: opacity 0.15s ease;
}

.tk-chart-tooltip {
  position: absolute;
  top: 6px;
  transform: translateX(-50%);
  background: rgba(24, 36, 47, 0.96);
  color: #f8fafc;
  border-radius: 10px;
  padding: 0.58rem 0.82rem;
  min-width: 190px;
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.22);
  pointer-events: none;
  z-index: 4;
  font-size: 0.78rem;
}

.tk-tt-head {
  font-weight: 700;
  color: #ffffff;
  padding-bottom: 0.3rem;
  margin-bottom: 0.32rem;
  border-bottom: 1px solid rgba(255, 255, 255, 0.12);
}

.tk-tt-row {
  display: flex;
  justify-content: space-between;
  gap: 0.8rem;
  margin-top: 0.2rem;
  color: #cbd5e1;
}

.tk-tt-row strong {
  color: #ffffff;
  font-variant-numeric: tabular-nums;
}

.tk-num {
  font-variant-numeric: tabular-nums;
}

/* ----- Donut & trạng thái đơn ----- */
.ad-donut {
  width: 148px;
  height: 148px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  position: relative;
  box-shadow: inset 0 0 0 1px rgba(15, 23, 42, 0.04);
}

.ad-donut::after {
  content: '';
  position: absolute;
  inset: 24px;
  background: #ffffff;
  border-radius: 50%;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.06);
}

.ad-donut span {
  position: relative;
  z-index: 1;
  font-size: 1.4rem;
  font-weight: 700;
  color: var(--fs-text, #18242f);
  text-align: center;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.ad-donut small {
  display: block;
  font-size: 0.72rem;
  font-weight: 500;
  color: #64748b;
  margin-top: 2px;
}

.tk-status-list {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.tk-status-item {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.28rem 0.35rem;
  border-radius: 8px;
  transition: background-color 0.12s ease;
}

.tk-status-item:hover {
  background: #f8fafc;
}

.ad-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  flex: none;
}

.tk-status-name {
  color: #334155;
  min-width: 105px;
}

.tk-mini-bar {
  flex: 1 1 60px;
  height: 6px;
  background: #eef2f7;
  border-radius: 999px;
  overflow: hidden;
}

.tk-mini-bar span {
  display: block;
  height: 100%;
  border-radius: 999px;
}

.tk-pct {
  min-width: 3rem;
  text-align: right;
  color: #64748b;
}

/* ----- Bảng & xếp hạng ----- */
.tk-table-wrap {
  border-radius: 12px;
  border: 1px solid #eef2f7;
  overflow: hidden;
}

.tk-table thead th {
  background: #f8fafc !important;
  color: #475569 !important;
  font-size: 0.75rem;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: 0.03em;
  padding: 0.65rem 0.75rem;
  border-bottom: 1px solid #e2e8f0;
}

.tk-table tbody td {
  padding: 0.65rem 0.75rem;
  vertical-align: middle;
  font-size: 0.85rem;
  border-bottom: 1px solid #f1f5f9;
}

.tk-table tbody tr:last-child td {
  border-bottom: 0;
}

.tk-table tbody tr:hover td {
  background: #f8fbff;
}

.tk-variant-pill {
  display: inline-block;
  padding: 0.18rem 0.55rem;
  border-radius: 6px;
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
  color: #334155;
  font-size: 0.76rem;
  font-weight: 600;
}

.tk-rank li {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 0.55rem 0.4rem;
  border-bottom: 1px solid #f1f5f9;
  border-radius: 8px;
  font-size: 0.87rem;
  transition: background-color 0.12s ease;
}

.tk-rank li:hover {
  background: #f8fbff;
}

.tk-rank li:last-child {
  border-bottom: 0;
}

.tk-hang {
  width: 1.75rem;
  height: 1.75rem;
  border-radius: 50%;
  background: #f1f5f9;
  color: #475569;
  font-weight: 700;
  font-size: 0.78rem;
  display: inline-grid;
  place-items: center;
  flex: none;
}

.tk-hang-sm {
  width: 1.5rem;
  height: 1.5rem;
  font-size: 0.74rem;
}

.tk-hang.is-top-1 {
  background: #fef3c7;
  color: #b45309;
  border: 1px solid #fde68a;
}

.tk-hang.is-top-2 {
  background: #e2e8f0;
  color: #334155;
  border: 1px solid #cbd5e1;
}

.tk-hang.is-top-3 {
  background: #ffedd5;
  color: #c2410c;
  border: 1px solid #fed7aa;
}

.tk-ten {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.tk-rank-money {
  color: var(--fs-text, #18242f);
  font-weight: 700;
  font-size: 0.88rem;
}

.tk-sp-link {
  font-weight: 600;
  color: var(--fs-text, #18242f);
  text-decoration: none;
}

.tk-sp-link:hover {
  color: #0977ec;
  text-decoration: underline;
}

/* ----- Phương thức & loại đơn ----- */
.tk-pt-list {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}

.tk-loai-item {
  margin-bottom: 0.85rem;
}

.tk-loai-item:last-child {
  margin-bottom: 0;
}

.tk-progress {
  height: 8px;
  border-radius: 999px;
  background: #eef2f7;
  overflow: hidden;
}

.tk-progress-bar {
  background: #0977ec;
  border-radius: 999px;
}

/* ----- Sắp hết hàng ----- */
.tk-sap-het {
  max-height: 365px;
  overflow-y: auto;
  padding-right: 0.25rem;
  scrollbar-width: thin;
  scrollbar-color: #cbd5e1 transparent;
}

.tk-sap-het::-webkit-scrollbar {
  width: 6px;
}

.tk-sap-het::-webkit-scrollbar-thumb {
  background: #cbd5e1;
  border-radius: 999px;
}

.tk-sap-het li {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.55rem 0.4rem;
  border-bottom: 1px solid #f1f5f9;
  border-radius: 8px;
  font-size: 0.87rem;
  transition: background-color 0.12s ease;
}

.tk-sap-het li:hover {
  background: #f8fbff;
}

.tk-sap-het li:last-child {
  border-bottom: 0;
}

/* ----- Khung giờ & giao ca (khối ẩn GD3) ----- */
.tk-sec-ico {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  display: inline-grid;
  place-items: center;
  font-size: 0.92rem;
  background: #f1f5f9;
  color: #475569;
  flex: none;
}

.tk-sec-sub {
  font-size: 0.78rem;
  color: #64748b;
}

.tk-ops-link {
  font-size: 0.8rem;
  font-weight: 600;
  color: #0977ec;
  text-decoration: none;
}

.tk-tot { color: #15803d; }
.tk-xau { color: #be123c; }
.tk-vua { color: #d97706; }

.tk-gio { display: flex; align-items: flex-end; gap: 3px; height: 170px; padding-top: 6px; }
.tk-gio-cot { flex: 1 1 0; display: flex; flex-direction: column; align-items: center; justify-content: flex-end; height: 100%; min-width: 0; }
.tk-gio-thanh { width: 100%; max-width: 22px; background: #0977ec; border-radius: 4px 4px 0 0; }
.tk-gio-cot small { font-size: 0.7rem; color: #7a8696; height: 1rem; margin-top: 4px; }
.tk-gc-so { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; }
.tk-gc-so div { background: #f7f9fc; border-radius: 10px; padding: 0.6rem 0.75rem; display: flex; flex-direction: column; }
.tk-gc-so span { font-size: 0.78rem; color: #7a8696; }
.tk-gc-so b { font-size: 1.05rem; }

/* ----- Cảnh báo khoảng ngày ----- */
.tk-date-alert {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.5rem;
  padding: 0.55rem 0.85rem;
  border-radius: 10px;
  font-size: 0.82rem;
}

.tk-date-alert.is-warn {
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
}

.tk-date-alert.is-danger {
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
}
</style>
