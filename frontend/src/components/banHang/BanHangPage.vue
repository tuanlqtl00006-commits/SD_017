<script setup>
// Bán hàng tại quầy: mỗi tab là một hóa đơn chờ (lưu ở CSDL, thêm sản phẩm là trừ kho).
// Tự chọn phiếu giảm nhiều nhất, có giao hàng, thanh toán tiền mặt / chuyển khoản / kết hợp. Phải vào ca mới bán được.
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import QRCode from 'qrcode'
import api from '../../services/api'
import ChonKhach from './ChonKhach.vue'
import TimSanPham from './TimSanPham.vue'
import QuetMaModal from './QuetMaModal.vue'
import BaseModal from '../common/BaseModal.vue'
import ConfirmDialog from '../common/ConfirmDialog.vue'
import MoneyInput from '../common/MoneyInput.vue'
import GiaoCaModal from '../giaoCa/GiaoCaModal.vue'
import DiaChiHanhChinhSelect from '../common/DiaChiHanhChinhSelect.vue'
import VanChuyenLogo from '../common/VanChuyenLogo.vue'
import KhachHangAddressModal from '../KhachHangAddressModal.vue'
import { useGiaoCa } from '../../composables/useGiaoCa'
import { useAuth } from '../../composables/useAuth'
import { useToast } from '../../composables/useToast'
import { NGAN_HANG, PHUONG_THUC, daCauHinhNganHang } from '../../constants/thanhToan'
import { formatMoney } from '../../utils/format'
import { dongTienDon } from '../../utils/tienDon'
import { thongTinPhieu } from '../../utils/tinhPhieu'
import { guiManHinhKhach, moCuaSoManHinhKhach, ngheLenhTuManKhach } from '../../utils/manHinhKhach'
import { formatPhanTram } from '../../utils/giamGia'
import { loiSdt } from '../../utils/kiemTra'
import { taoHtmlHoaDon } from '../../utils/hoaDonIn'
import { duocMienPhiVanChuyen } from '../../utils/phiVanChuyen'
import { dungCaiDatVanChuyen } from '../../services/caiDatVanChuyen'
import { SO_LUONG_TOI_DA, chuoiVietQR, dangGiamTheoDot, goiYPhieuMoi, phiGiaoHang, tienGiamDot, tinhThanhToan, tongSoLuong, tongTienHang } from '../../utils/banHang'
import { useAutoRefresh } from '../../composables/useAutoRefresh'

const DON_VI_VAN_CHUYEN = 'Giao Hàng Nhanh'

const SO_HOA_DON_CHO_TOI_DA = 10
const router = useRouter()
const toast = useToast()
const giaoCa = useGiaoCa()
// Quản lý có toàn quyền: bán hàng không bắt nhận ca / giao ca; nhân viên phải vào ca trước
const auth = useAuth()
const canVaoCa = computed(() => !auth.laQuanLy.value && !giaoCa.dangTrongCa.value)

/* ===================== Hóa đơn chờ (CSDL) ===================== */
const dsCho = ref([]) // [{ id, maHoaDon, khach, items, tongTienHang, soLuong, coGiaDoi }]
const dangChon = ref(null)
const daTaiCho = ref(false)
const dangLam = ref(false) // đang gọi API thêm / sửa / xóa
// Phần nhập liệu thanh toán của từng hóa đơn chờ (lưu phiên làm việc để không mất khi chuyển trang)
const KHOA_STORAGE_PHU = 'footstyle_ban_hang_phu'
function docPhuTuStorage() {
  try {
    const raw = sessionStorage.getItem(KHOA_STORAGE_PHU)
    return raw ? JSON.parse(raw) : {}
  } catch {
    return {}
  }
}
function luuPhuVaoStorage() {
  try {
    sessionStorage.setItem(KHOA_STORAGE_PHU, JSON.stringify(phu))
  } catch {
    // bỏ qua lỗi
  }
}

const daLuuPhu = docPhuTuStorage()
const phu = reactive(daLuuPhu || {})
watch(phu, luuPhuVaoStorage, { deep: true })

function phuMoi(id = null) {
  const khoiTao = {
    maPhieu: '', // luôn là phiếu giảm nhiều nhất do hệ thống tự áp (taiPhieu), nhân viên không chọn
    soTienGiam: null, // số tiền giảm của phiếu đã chốt (không tự cập nhật khi phiếu bị sửa)
    giuNguyenGiamCu: false, // true nếu nhân viên chọn Hủy (giữ nguyên giảm cũ)
    khongDungPhieu: false, // true nếu nhân viên đã chọn thanh toán không dùng phiếu: không tự áp lại phiếu nào
    ghiChu: '',
    phuongThuc: 'TIEN_MAT',
    tienMat: '',
    tienMatTay: false, // true: nhân viên đã tự sửa số tiền khách đưa, không tự điền lại
    chuyenKhoan: '',
    maGiaoDich: '',
    giaoHang: false,
    nguoiNhan: { hoTen: '', sdt: '', tinhThanh: '', phuongXa: '', diaChiCuThe: '' },
  }
  if (id && daLuuPhu && daLuuPhu[id]) {
    return Object.assign(khoiTao, daLuuPhu[id])
  }
  return khoiTao
}
const RONG = Object.freeze({ id: null, maHoaDon: '', khach: null, items: [], tongTienHang: 0, soLuong: 0, coGiaDoi: false })
const PHU_RONG = reactive(phuMoi()) // khi chưa có hóa đơn chờ nào
const hdServer = computed(() => dsCho.value.find((h) => h.id === dangChon.value) ?? dsCho.value[0] ?? RONG)
const hd = computed(() => {
  const h = hdServer.value
  return { ...h, ten: h.maHoaDon || 'Hóa đơn mới', gio: h.items, p: (h.id && phu[h.id]) || PHU_RONG }
})

// Tăng mỗi lần chính màn này đổi hóa đơn chờ: taiChoNgam dùng để bỏ kết quả đã cũ (tab vừa ghi không nhận tin của chính nó)
let lanDoiCho = 0

function thayHoaDon(moi) {
  lanDoiCho++
  if (!phu[moi.id]) phu[moi.id] = phuMoi()
  const i = dsCho.value.findIndex((h) => h.id === moi.id)
  if (i >= 0) dsCho.value.splice(i, 1, moi)
  else dsCho.value.push(moi)
}

async function taiHoaDonCho() {
  try {
    dsCho.value = (await api.get('/ban-hang/hoa-don-cho')).data || []
    for (const h of dsCho.value) if (!phu[h.id]) phu[h.id] = phuMoi()
    if (!dsCho.value.some((h) => h.id === dangChon.value)) dangChon.value = dsCho.value[0]?.id ?? null
  } catch (e) {
    toast.error(e.message || 'Không tải được hóa đơn chờ.')
  } finally {
    daTaiCho.value = true
  }
}

// Hóa đơn chờ đổi ở cửa sổ / máy khác, hoặc giá / đợt giảm giá vừa đổi (dòng cũ giữ giá, chỉ hiện "Giá mới"): cập nhật, không cần F5.
// Hỏi lại định kỳ để bắt đợt giảm giá tự bắt đầu / kết thúc theo giờ (không có tin báo).
// Phiếu giảm giá KHÔNG tải lại ở đây: mức giảm chỉ đổi khi nhân viên đã được báo lúc thanh toán (PHIEU_THAY_DOI)
async function taiChoNgam() {
  let lan, ds
  do {
    lan = lanDoiCho
    ds = (await api.get('/ban-hang/hoa-don-cho')).data || []
  } while (lan !== lanDoiCho) // vừa quét thêm hàng trong lúc đang tải: kết quả vừa nhận đã cũ, lấy lại
  dsCho.value = ds
  for (const h of ds) if (!phu[h.id]) phu[h.id] = phuMoi()
  if (!ds.some((h) => h.id === dangChon.value)) dangChon.value = ds[0]?.id ?? null
}
useAutoRefresh(taiChoNgam, 3000, {
  chuKyMs: 30_000,
  chuDe: ['hoa-don', 'san-pham', 'ton-kho', 'giam-gia'],
  coTheTai: () => daTaiCho.value && !dangGui.value,
  // Con trỏ thường nằm sẵn ở ô quét mã. Ô quét mã, tiền khách đưa, người nhận lưu riêng nên tải lại không đè;
  // chỉ ô số lượng (type=number) hiện giá trị từ máy chủ nên đang gõ dở thì mới chờ
  oChanTai: (o) => o.type === 'number',
})

// Tải ngầm danh sách phiếu để bắt kịp khi phiếu bị sửa / tạo mới / ngừng hoạt động ở tab khác và tự áp phiếu tốt nhất
useAutoRefresh(
  async () => {
    const h = hd.value
    if (!h.id || !h.gio.length) return
    try {
      const moi = (await api.get('/ban-hang/phieu-giam-gia', { params: { idKhachHang: h.khach?.id, tongTien: tienHang.value } })).data
      if (Array.isArray(moi) && hd.value.id === h.id) dongBoPhieuTotNhat(h, moi)
    } catch {
      // bỏ qua lỗi tải ngầm
    }
  },
  3000,
  {
    chuKyMs: 15_000,
    chuDe: ['phieu-giam-gia'],
    coTheTai: () => daTaiCho.value && !dangGui.value,
  },
)

/** Lỗi khi thao tác hóa đơn chờ: hóa đơn đã đóng ở cửa sổ khác thì tải lại danh sách. */
function baoLoiCho(e, macDinh) {
  toast.error(e.message || macDinh)
  if (e.code === 'HOA_DON_CHO_DA_DONG' || e.status === 404) taiHoaDonCho()
  if (e.code === 'HET_HANG') timSp.value?.taiLai()
  // Ca nhận từ hôm trước chưa giao: mở hộp Ca làm việc để giao ca đó
  if (e.code === 'CA_CU_CHUA_GIAO') moCa.value = true
}

async function themHoaDon() {
  if (dsCho.value.length >= SO_HOA_DON_CHO_TOI_DA) {
    toast.error(`Tối đa ${SO_HOA_DON_CHO_TOI_DA} hóa đơn chờ. Vui lòng thanh toán hoặc hủy bớt.`)
    return null
  }
  if (canVaoCa.value) {
    toast.error('Bạn chưa vào ca.')
    moCa.value = true
    return null
  }
  try {
    const moi = (await api.post('/ban-hang/hoa-don-cho')).data
    thayHoaDon(moi)
    dangChon.value = moi.id
    return moi
  } catch (e) {
    baoLoiCho(e, 'Không tạo được hóa đơn chờ.')
    return null
  }
}
const xoaHd = ref(null)
function hoiXoaHoaDon(h) {
  if (h.items.length) xoaHd.value = h
  else xoaHoaDon(h)
}
async function xoaHoaDon(h) {
  xoaHd.value = null
  try {
    await api.delete(`/ban-hang/hoa-don-cho/${h.id}`)
    if (h.items.length) toast.success(`Đã hủy ${h.maHoaDon}, trả ${h.soLuong} sản phẩm về kho.`)
    timSp.value?.taiLai()
  } catch (e) {
    if (e.code !== 'HOA_DON_CHO_DA_DONG' && e.status !== 404) {
      baoLoiCho(e, 'Không hủy được hóa đơn chờ.')
      return
    }
  }
  lanDoiCho++
  const i = dsCho.value.findIndex((x) => x.id === h.id)
  if (i >= 0) dsCho.value.splice(i, 1)
  delete phu[h.id]
  if (dangChon.value === h.id) dangChon.value = dsCho.value[Math.max(0, i - 1)]?.id ?? null
}

/* ===================== Giỏ hàng ===================== */
const timSp = ref(null) // bảng chọn sản phẩm (chỉ có khi hộp thoại đang mở)
const moChonSp = ref(false)

/* ----- Quét mã: máy quét hoặc camera ----- */
const maQuet = ref('')
const moCamera = ref(false)
async function quetMa(giaTri) {
  const m = String(giaTri ?? maQuet.value).trim()
  if (!m) return
  try {
    const sp = (await api.get(`/ban-hang/san-pham/ma/${encodeURIComponent(m)}`)).data
    await themSanPham(sp, null, 1)
    maQuet.value = ''
  } catch (e) {
    toast.error(e.message || `Không tìm thấy sản phẩm có mã ${m}.`)
  }
}
function onMaCamera(giaTri) {
  moCamera.value = false
  quetMa(giaTri)
}
/* ----- Giá đổi khi sản phẩm đã có trong hóa đơn -----
 * Dòng đã thêm giữ giá lúc thêm. Thêm lại sản phẩm đã đổi giá thì hiện popup hỏi: bấm OK thêm dòng mới theo giá mới, bấm Hủy không thêm. */
const hoiGia = ref(null) // { ten, ma, donGiaCu, donGiaMoi, soLuong, idBienThe, dong, soLuongMoi }
function moHoiGia(e, extra = {}) {
  if (e?.code !== 'GIA_THAY_DOI' || !e.chiTiet?.idBienThe) return false
  hoiGia.value = { ...e.chiTiet, ...extra }
  return true
}
async function dongYGiaMoi() {
  const g = hoiGia.value
  if (!g) return
  hoiGia.value = null
  await themSanPham({ id: g.idBienThe, tenSanPham: g.ten, maSpct: g.ma }, null, g.soLuong, true)
}

/* Đợt giảm giá thay đổi sau khi sản phẩm đã vào giỏ: dòng đã thêm giữ giá lúc thêm (giá gốc gạch ngang dưới giá sau giảm),
 * bấm Thanh toán không hỏi lại (góp ý 19/11). */

async function themSanPham(sp, loiQuet, soLuong = 1, opt = false) {
  const xacNhanGiaMoi = typeof opt === 'boolean' ? opt : Boolean(opt?.xacNhanGiaMoi)
  const giuGiaCu = typeof opt === 'object' ? Boolean(opt?.giuGiaCu) : false
  if (!sp) {
    toast.error(loiQuet)
    return
  }
  if (dangLam.value) return
  dangLam.value = true
  try {
    // Chưa có hóa đơn chờ thì tự tạo rồi thêm sản phẩm vào
    let id = hdServer.value.id
    if (!id) id = (await themHoaDon())?.id
    if (!id) return
    const body = { idBienThe: sp.id, soLuong }
    if (xacNhanGiaMoi) body.xacNhanGiaMoi = true
    if (giuGiaCu) body.giuGiaCu = true
    thayHoaDon((await api.post(`/ban-hang/hoa-don-cho/${id}/san-pham`, body)).data)
    timSp.value?.taiLai()
    toast.success(`Đã thêm ${soLuong} × ${sp.tenSanPham || sp.ten || sp.maSpct || 'sản phẩm'} vào ${hdServer.value.maHoaDon || 'hóa đơn'}.`)
  } catch (e) {
    if (!moHoiGia(e)) baoLoiCho(e, 'Không thêm được sản phẩm.')
  } finally {
    dangLam.value = false
  }
}
async function doiSl(d, giaTri, opt = false) {
  const xacNhanGiaMoi = typeof opt === 'boolean' ? opt : Boolean(opt?.xacNhanGiaMoi)
  const giuGiaCu = typeof opt === 'object' ? Boolean(opt?.giuGiaCu) : false
  const sl = Math.floor(Number(giaTri))
  const toiDa = toiDaDong(d) // theo tổng cả biến thể (mọi dòng cùng biến thể)
  if (!Number.isFinite(sl) || sl < 1) {
    toast.error('Số lượng tối thiểu là 1. Muốn bỏ sản phẩm thì bấm nút xóa.')
    return
  }
  if (sl > toiDa) {
    toast.error(`${d.ten} chỉ còn ${khoBienThe(d).conLai} sản phẩm trong kho (giỏ đã có ${khoBienThe(d).daLay}, tối đa ${toiDa} cho dòng này).`)
    return
  }
  if (sl === d.soLuong || dangLam.value) return
  dangLam.value = true
  try {
    const body = { soLuong: sl }
    if (xacNhanGiaMoi) body.xacNhanGiaMoi = true
    if (giuGiaCu) body.giuGiaCu = true
    thayHoaDon((await api.put(`/ban-hang/hoa-don-cho/${hdServer.value.id}/chi-tiet/${d.id}`, body)).data)
    timSp.value?.taiLai()
    toast.success(`Đã đổi số lượng ${d.ten} thành ${sl}.`)
  } catch (e) {
    if (!moHoiGia(e, { dong: d, soLuongMoi: sl })) baoLoiCho(e, 'Không đổi được số lượng.')
  } finally {
    dangLam.value = false
  }
}
/* Góp ý 21/11: gõ số lượng ở dòng giỏ quá tồn kho (vd 101 khi còn 100) hoặc dưới 1 thì tự đưa về tối đa / tối thiểu
 * (ô hiện ngay số mới), không giữ số sai để nhân viên tự sửa. */
function nhapSlDong(d, el) {
  const n = Math.floor(Number(el.value))
  const toiDa = toiDaDong(d)
  const v = !Number.isFinite(n) || n < 1 ? 1 : Math.min(n, toiDa)
  if (String(v) !== String(el.value)) {
    el.value = v
    toast.error(Number.isFinite(n) && n > toiDa
      ? `${d.ten} chỉ còn ${khoBienThe(d).conLai} sản phẩm trong kho, đã đưa số lượng về tối đa ${v}.`
      : 'Số lượng tối thiểu là 1, đã đưa về 1. Muốn bỏ sản phẩm thì bấm nút xóa.')
  }
  doiSl(d, v)
}
const dongSapBo = ref(null) // dòng đang chờ nhân viên xác nhận bỏ khỏi hóa đơn
async function xoaDong(d) {
  dongSapBo.value = null
  if (dangLam.value) return
  dangLam.value = true
  try {
    thayHoaDon((await api.delete(`/ban-hang/hoa-don-cho/${hdServer.value.id}/chi-tiet/${d.id}`)).data)
    timSp.value?.taiLai()
  } catch (e) {
    baoLoiCho(e, 'Không bỏ được sản phẩm.')
  } finally {
    dangLam.value = false
  }
}

async function capNhatGiaGio() {
  if (!hdServer.value.id || dangLam.value) return
  dangLam.value = true
  try {
    thayHoaDon((await api.post(`/ban-hang/hoa-don-cho/${hdServer.value.id}/cap-nhat-gia`)).data)
    timSp.value?.taiLai()
    toast.success('Đã cập nhật giá sản phẩm mới nhất cho hóa đơn.')
  } catch (e) {
    baoLoiCho(e, 'Không cập nhật được giá mới.')
  } finally {
    dangLam.value = false
  }
}

const tienHang = computed(() => tongTienHang(hd.value.gio))
const giamDot = computed(() => tienGiamDot(hd.value.gio))

/** Dòng có biến thể trùng với dòng khác trong giỏ (cùng sản phẩm, khác giá / khác đợt giảm giá). */
const trungBienThe = (d) => hd.value.gio.filter((x) => x.idBienThe === d.idBienThe).length > 1

/* Góp ý 23/11 (Task 1.1): một biến thể có thể tách thành nhiều dòng (giá đổi). Kho còn (tonKho) là số còn lại của CẢ biến thể
 * sau khi đã giữ cho mọi dòng, nên khóa / mở nút + đồng loạt theo tổng: tổng số lượng các dòng >= tồn kho khả dụng
 * (= còn lại + đã giữ cho các dòng) thì khóa + ở mọi dòng của biến thể; giảm bớt ở dòng nào thì mở lại cho cả biến thể. */
const dongCungBienThe = (d) => hd.value.gio.filter((x) => x.idBienThe === d.idBienThe)
function khoBienThe(d) {
  const ds = dongCungBienThe(d)
  const conLai = Math.min(...ds.map((x) => Number(x.tonKho ?? 0)))
  const daLay = ds.reduce((t, x) => t + Number(x.soLuong || 0), 0)
  return { conLai: Math.max(0, conLai), daLay, khaDung: daLay + Math.max(0, conLai) }
}
const hetKhoBienThe = (d) => {
  const k = khoBienThe(d)
  return k.daLay >= k.khaDung
}
/** Số lượng tối đa cho một dòng: số đang có + phần kho còn lại của cả biến thể (không vượt giới hạn mỗi dòng). */
const toiDaDong = (d) => Math.min(SO_LUONG_TOI_DA, Number(d.soLuong || 0) + khoBienThe(d).conLai)

/* Chữ đỏ khi giá đổi lúc đang lên đơn (góp ý 21/11, 23/11 Task 1.2): mỗi dòng giữ lịch sử giá CỦA RIÊNG NÓ
 * "giá của dòng thêm trước → giá dòng này" (dòng thêm trước gần nhất có giá khác, cùng biến thể). Thêm dòng giá mới lần 3, 4...
 * không xóa chữ đỏ của các dòng đã có.
 * 24/11: luôn chỉ HAI giá "cũ → mới" (không nối 2.120.000 → 2.200.000 → 1.650.000). Giá đổi khi đang lên đơn thì dòng đang có để im;
 * chỉ khi thêm sản phẩm và bấm OK ở hộp "đã đổi giá" thì dòng giá mới mới hiện "giá cũ → giá mới". */
function chuGiaDoi(d) {
  const ds = dongCungBienThe(d).slice().sort((a, b) => Number(a.id) - Number(b.id))
  const truoc = ds.filter((x) => Number(x.id) < Number(d.id) && Number(x.donGia) !== Number(d.donGia))
  // Dòng đầu của biến thể (hoặc khi xóa dòng trên làm dòng dưới dồn lên đầu) không hiện chữ đỏ giá đổi
  if (!truoc.length) return ''
  const giaTruoc = d.giaTruocDoi != null && Number(d.giaTruocDoi) !== Number(d.donGia)
    ? d.giaTruocDoi
    : truoc[truoc.length - 1].donGia
  return giaTruoc !== null ? `${formatMoney(giaTruoc)} → ${formatMoney(d.donGia)}` : ''
}

/* Bảng "Chọn sản phẩm" (góp ý 16/11 [00:00-00:44], 23/11): biến thể đang có trong giỏ mà giá / đợt vừa đổi và chưa có dòng theo giá
 * hiện tại thì bảng hiện giá như dòng thêm gần nhất trong giỏ; bấm Thêm -> popup "sản phẩm đã đổi giá" -> OK mới có dòng giá mới
 * và bảng hiện giá mới. Biến thể chưa có trong giỏ thì hiện giá hiện tại như thường. */
// Mỗi biến thể trong giỏ: các đơn giá đang có + giá của dòng thêm gần nhất. Bảng tự so với giá hiện tại nó vừa tải
// (không chờ giỏ tải lại - giỏ hoãn tải khi con trỏ đang ở ô số lượng).
const giaTheoGio = computed(() => {
  const m = {}
  for (const d of hd.value.gio) {
    if (m[d.idBienThe]) continue
    const ds = dongCungBienThe(d)
    const moiNhat = ds.reduce((a, b) => (Number(b.id) > Number(a.id) ? b : a))
    m[d.idBienThe] = {
      cacGia: ds.map((x) => Number(x.donGia)),
      moiNhat: { donGia: Number(moiNhat.donGia), giaGoc: Number(moiNhat.giaGoc) || Number(moiNhat.donGia), phanTramGiam: phanTramGiamDong(moiNhat) },
    }
  }
  return m
})

const phanTramGiamDong = (d) => {
  if (d.phanTramGiam && Number(d.phanTramGiam) > 0) return Number(d.phanTramGiam)
  if (d.giaGoc && d.donGia && Number(d.giaGoc) > Number(d.donGia)) {
    return Math.round(((Number(d.giaGoc) - Number(d.donGia)) / Number(d.giaGoc)) * 100)
  }
  return 0
}

/* ===================== Phiếu giảm giá ===================== */
const phieus = ref([])
const dangTaiPhieu = ref(false)
const daTaiPhieu = ref(false)
let henPhieu = null
function dongBoPhieuTotNhat(h, ds) {
  phieus.value = ds
  daTaiPhieu.value = true
  if (h.p.khongDungPhieu) return
  const tot = ds.find((p) => p.apDungDuoc) ?? null
  if (tot) {
    h.p.maPhieu = tot.ma
    h.p.soTienGiam = Number(tot.soTienGiam) || 0
    h.p.giuNguyenGiamCu = false
  } else {
    h.p.maPhieu = ''
    h.p.soTienGiam = null
    h.p.giuNguyenGiamCu = false
  }
}
async function taiPhieu() {
  const h = hd.value
  if (!h.gio.length) {
    phieus.value = []
    daTaiPhieu.value = false
    h.p.maPhieu = ''
    h.p.soTienGiam = null
    h.p.giuNguyenGiamCu = false
    h.p.khongDungPhieu = false
    return
  }
  dangTaiPhieu.value = true
  try {
    const moi = (await api.get('/ban-hang/phieu-giam-gia', { params: { idKhachHang: h.khach?.id, tongTien: tienHang.value } })).data
    const ds = Array.isArray(moi) ? moi : []
    if (hd.value.id === h.id) dongBoPhieuTotNhat(h, ds)
  } catch (e) {
    phieus.value = []
    toast.error(e.message || 'Không tải được phiếu giảm giá.')
  } finally {
    dangTaiPhieu.value = false
  }
}
watch(
  () => [hd.value.id, hd.value.khach?.id, tienHang.value],
  () => {
    clearTimeout(henPhieu)
    henPhieu = setTimeout(taiPhieu, 300)
  },
  { immediate: true },
)
const phieuChon = computed(() => phieus.value.find((p) => p.ma === hd.value.p.maPhieu) ?? null)
// Phiếu đang giữ mà KHÔNG còn dùng được (hết điều kiện / bị hủy / hết lượt): vẫn giữ trên đơn tới lúc bấm Thanh toán (luật 21/11),
// nhưng KHÔNG trừ tiền (góp ý 25/11: đơn chưa đủ 2 triệu mà vẫn trừ 1,5 triệu, tổng về 0 đ).
const phieuHetDieuKien = computed(() => !!hd.value.p.maPhieu && daTaiPhieu.value && !dangTaiPhieu.value && !phieuChon.value?.apDungDuoc)
const giamPhieu = computed(() => {
  if (!hd.value.p.maPhieu || phieuHetDieuKien.value) return 0
  // Phiếu còn dùng được: giữ mức đã chốt lúc áp (phiếu bị sửa mức thì bấm Thanh toán mới hỏi), không vượt tiền hàng
  const giam = hd.value.p.soTienGiam != null ? Number(hd.value.p.soTienGiam) : phieuChon.value?.apDungDuoc ? Number(phieuChon.value.soTienGiam) : 0
  return Math.max(0, Math.min(giam, tienHang.value))
})
const loiPhieu = computed(() => {
  if (!phieuHetDieuKien.value) return ''
  const lyDo = String(phieuChon.value?.lyDo || 'đã ngừng hoạt động hoặc hết lượt')
    .replace(/^Phiếu(?:\s+giảm giá)?\s+/i, '')
    .replace(/\s*\(còn thiếu ([^)]+?)(?:\s+để áp dụng phiếu)?\)/i, ', thiếu $1')
    .replace(/\.$/, '')
  const tot = phieuTotHon.value
  const goiY = tot ? ` Bấm ★ đổi sang ${tot.ma} (-${formatMoney(tot.soTienGiam)}).` : ''
  return `Phiếu ${hd.value.p.maPhieu} chưa áp dụng (${lyDo}).${goiY}`
})
// Phiếu giảm nhiều nhất đang dùng được (máy chủ trả danh sách đã xếp giảm nhiều nhất lên đầu).
// Đơn đang áp phiếu khác giảm ít hơn (hoặc chưa áp / phiếu đang áp hết hiệu lực) thì hiện nút nhỏ "Đổi phiếu tốt nhất";
// hệ thống không tự đổi (góp ý 21/11), nhân viên bấm mới đổi.
const phieuTotHon = computed(() => {
  const tot = phieus.value.find((p) => p.apDungDuoc)
  if (!tot || dangTaiPhieu.value || tot.ma === hd.value.p.maPhieu) return null
  const dangDungDuoc = phieuChon.value?.apDungDuoc && giamPhieu.value > 0
  return dangDungDuoc && giamPhieu.value >= Number(tot.soTienGiam) ? null : tot
})
function doiPhieuTotNhat() {
  const tot = phieuTotHon.value
  if (!tot) return
  const p = hd.value.p
  p.maPhieu = tot.ma
  p.soTienGiam = Number(tot.soTienGiam)
  p.giuNguyenGiamCu = false
  p.khongDungPhieu = false
}
// Ghi chú dưới dòng phiếu: mua thêm bao nhiêu (tiền và số sản phẩm trong giỏ) thì hệ thống đổi sang phiếu mới giảm nhiều hơn
const goiYPhieu = computed(() => goiYPhieuMoi(phieus.value, tienHang.value, hd.value.gio, phieuChon.value))

/* ===================== Khách ===================== */
async function chonKhach(k) {
  let id = hdServer.value.id
  if (!id) id = (await themHoaDon())?.id
  if (!id) return
  try {
    thayHoaDon((await api.put(`/ban-hang/hoa-don-cho/${id}/khach-hang`, { idKhachHang: k?.id ?? null })).data)
  } catch (e) {
    baoLoiCho(e, 'Không đổi được khách hàng.')
    return
  }
  // Khi người dùng bấm về Khách lẻ (k === null): xóa sạch thông tin người nhận và địa chỉ giao hàng
  if (!k) {
    if (phu[id]) {
      Object.assign(phu[id].nguoiNhan, { hoTen: '', sdt: '', tinhThanh: '', phuongXa: '', diaChiCuThe: '' })
    }
    daChamGiao.value = false
    daChamSdtNhan.value = false
  } else if (phu[id]?.giaoHang) {
    // Khi chọn khách mới và đang bật giao hàng: tự động nạp thông tin khách mới và địa chỉ mặc định
    await dienNguoiNhan(true)
  }
}

/* ===================== Giao hàng ===================== */
// Đơn đạt ngưỡng miễn phí vận chuyển (Cài đặt → Cài đặt free ship): không thu phí giao, ô phí thay bằng chữ "Miễn phí" (máy chủ cũng tính 0)
const caiDatShip = dungCaiDatVanChuyen()
// Phí giao theo quãng đường từ cửa hàng tới địa chỉ nhận: máy chủ tính bằng API bản đồ (OpenStreetMap), đúng số sẽ thu lúc
// thanh toán. Chưa chọn tỉnh thì null (chưa tính); mất mạng thì tạm tính theo bảng tỉnh như máy chủ.
const phiShipTheoDiaChi = ref(null)
const soKmShip = ref(null)
const dangTinhPhiShip = ref(false)
let lanHoiPhiShip = 0
let henPhiShip = null
async function taiPhiShip() {
  const n = hd.value.p.nguoiNhan
  const lan = ++lanHoiPhiShip
  soKmShip.value = null
  if (!hd.value.p.giaoHang) {
    phiShipTheoDiaChi.value = 0
    return
  }
  if (!n.tinhThanh) {
    phiShipTheoDiaChi.value = null
    return
  }
  dangTinhPhiShip.value = true
  try {
    const d = (await api.get('/cua-hang/phi-van-chuyen', {
      params: { tinhThanh: n.tinhThanh, phuongXa: n.phuongXa || undefined, diaChi: n.diaChiCuThe?.trim() || undefined },
    })).data
    if (lan !== lanHoiPhiShip) return
    phiShipTheoDiaChi.value = Number(d?.phiVanChuyen) || 0
    soKmShip.value = d?.soKm ?? null
  } catch {
    if (lan === lanHoiPhiShip) phiShipTheoDiaChi.value = phiGiaoHang(n.tinhThanh, n.phuongXa)
  } finally {
    if (lan === lanHoiPhiShip) dangTinhPhiShip.value = false
  }
}
watch(
  () => [hd.value.id, hd.value.p.giaoHang, hd.value.p.nguoiNhan.tinhThanh, hd.value.p.nguoiNhan.phuongXa],
  () => {
    clearTimeout(henPhiShip)
    taiPhiShip()
  },
  { immediate: true },
)
watch(
  () => hd.value.p.nguoiNhan.diaChiCuThe,
  () => {
    clearTimeout(henPhiShip)
    henPhiShip = setTimeout(taiPhiShip, 500) // đang gõ số nhà thì chờ gõ xong mới hỏi
  },
)
// Phí vận chuyển: cố định theo địa chỉ nhận (hoặc 0 nếu đạt ngưỡng miễn phí vận chuyển)
const mienPhiShip = computed(() => hd.value.p.giaoHang && duocMienPhiVanChuyen(caiDatShip, tienHang.value))
const phiShipDon = computed(() => (mienPhiShip.value ? 0 : phiShipTheoDiaChi.value))
const phiShip = computed(() => phiShipDon.value ?? 0)
const chuPhiShip = computed(() =>
  dangTinhPhiShip.value && phiShipTheoDiaChi.value === null
    ? 'Đang tính phí…'
    : phiShipTheoDiaChi.value === null ? 'Chưa tính phí' : phiShipTheoDiaChi.value ? formatMoney(phiShipTheoDiaChi.value) : 'Miễn phí',
)
const diaChiGiao = computed(() => {
  const n = hd.value.p.nguoiNhan
  return [n.diaChiCuThe.trim(), n.phuongXa, n.tinhThanh].filter(Boolean).join(', ')
})
const loiGiao = computed(() => {
  if (!hd.value.p.giaoHang) return {}
  const n = hd.value.p.nguoiNhan
  const e = {}
  if (!n.hoTen.trim()) e.hoTen = 'Vui lòng nhập tên người nhận.'
  const loiSdtNhan = loiSdt((n.sdt || '').replace(/[\s.-]/g, ''), 'Vui lòng nhập số điện thoại người nhận.')
  if (loiSdtNhan) e.sdt = loiSdtNhan
  if (!n.tinhThanh) e.tinhThanh = 'Vui lòng chọn Tỉnh/Thành phố.'
  if (!n.phuongXa) e.phuongXa = 'Vui lòng chọn Phường/Xã.'
  if (!n.diaChiCuThe.trim()) e.diaChiCuThe = 'Vui lòng nhập địa chỉ cụ thể (số nhà, tên đường).'
  return e
})
const daChamGiao = ref(false)
const daChamSdtNhan = ref(false) // rời ô SĐT người nhận thì báo lỗi ngay, không đợi bấm Thanh toán
// SĐT chỉ nhận chữ số, tối đa 10 số
function nhapSdtNhan(e) {
  const so = e.target.value.replace(/\D/g, '').slice(0, 10)
  hd.value.p.nguoiNhan.sdt = so
  e.target.value = so
}
/** Điền sẵn người nhận theo khách đã chọn (địa chỉ mặc định); khách lẻ thì để trống cho nhân viên nhập một địa chỉ. */
async function dienNguoiNhan(epBuoc = false) {
  const h = hd.value
  const n = h.p.nguoiNhan
  if (!h.khach) {
    if (epBuoc) {
      Object.assign(n, { hoTen: '', sdt: '', tinhThanh: '', phuongXa: '', diaChiCuThe: '' })
      daChamGiao.value = false
      daChamSdtNhan.value = false
    }
    return
  }
  if (epBuoc) {
    n.hoTen = h.khach.hoTen || ''
    n.sdt = h.khach.sdt || ''
    n.tinhThanh = ''
    n.phuongXa = ''
    n.diaChiCuThe = ''
    daChamGiao.value = false
    daChamSdtNhan.value = false
  } else {
    n.hoTen = n.hoTen || h.khach.hoTen || ''
    n.sdt = n.sdt || h.khach.sdt || ''
    if (n.tinhThanh || n.diaChiCuThe) return
  }
  try {
    const ds = (await api.get(`/dia-chi/khach-hang/${h.khach.id}`)).data || []
    const dc = ds.find((d) => d.laDiaChiMacDinh) || ds[0]
    if (dc) {
      n.tinhThanh = dc.tinhThanhPho || ''
      n.phuongXa = dc.phuongXa || ''
      n.diaChiCuThe = dc.diaChiCuThe || ''
      if (dc.tenNguoiNhan) n.hoTen = dc.tenNguoiNhan
      if (dc.sdtNguoiNhan) n.sdt = dc.sdtNguoiNhan
    }
  } catch {
    // không lấy được địa chỉ thì nhân viên tự nhập
  }
}
function batGiaoHang(bat) {
  hd.value.p.giaoHang = bat
  daChamGiao.value = false
  daChamSdtNhan.value = false
  if (bat) dienNguoiNhan()
}

/* Sổ địa chỉ khách hàng trong bán hàng tại quầy: chọn địa chỉ cũ hoặc thêm địa chỉ mới */
const modalDiaChiKhach = ref({ open: false, moThemMoi: false })

function moChonDiaChiCu() {
  if (!hd.value.khach) {
    toast.error('Vui lòng chọn khách hàng thành viên trước để sử dụng sổ địa chỉ.')
    return
  }
  modalDiaChiKhach.value = { open: true, moThemMoi: false }
}

function apDungDiaChiGiao(dc) {
  if (!dc) return
  const n = hd.value.p.nguoiNhan
  n.hoTen = dc.tenNguoiNhan || hd.value.khach?.hoTen || n.hoTen
  n.sdt = dc.sdtNguoiNhan || hd.value.khach?.sdt || n.sdt
  n.tinhThanh = dc.tinhThanhPho || ''
  n.phuongXa = dc.phuongXa || ''
  n.diaChiCuThe = dc.diaChiCuThe || ''
  daChamGiao.value = false
  daChamSdtNhan.value = false
  toast.success('Đã áp dụng địa chỉ giao hàng.')
}

/* ===================== Thanh toán ===================== */
const tt = computed(() =>
  tinhThanhToan({
    tongTien: tienHang.value + phiShip.value,
    giam: giamPhieu.value,
    phuongThuc: hd.value.p.phuongThuc,
    tienMat: hd.value.p.tienMat,
    chuyenKhoan: hd.value.p.chuyenKhoan,
  }),
)
// Các dòng tiền cùng tên, cùng thứ tự với giỏ hàng / thanh toán online / chi tiết hóa đơn (utils/tienDon.js, review 05/11).
// "Tổng tiền hàng" theo giá gốc rồi trừ giảm theo đợt, trừ phiếu, cộng phí giao = tổng thanh toán (số lưu trong hóa đơn không đổi).
const tienDon = computed(() =>
  dongTienDon({
    tienHangSauDot: tienHang.value,
    giamTheoDot: giamDot.value,
    giamPhieu: giamPhieu.value,
    maPhieu: phieuChon.value && giamPhieu.value ? phieuChon.value.ma : '',
    coGiaoHang: hd.value.p.giaoHang,
    phiVanChuyen: phiShipDon.value,
    tongThanhToan: tt.value.phaiTra,
  }),
)
// Số tiền từng dòng trong hộp xác nhận: cùng cách ghi với khối "Thông tin đơn hàng"
function chuDongTien(d) {
  if (d.khoa === 'phi-van-chuyen') return d.so === null ? 'Chưa tính phí' : d.so ? formatMoney(d.so) : 'Miễn phí'
  if (d.khoa === 'phieu') return d.so ? `-${formatMoney(d.so)}` : 'Không dùng phiếu'
  return `${d.dau === '-' ? '-' : ''}${formatMoney(d.so)}`
}
const coQr = daCauHinhNganHang()
const qrUrl = ref('')
const noiDungCk = computed(() => `FOOTSTYLE ${hd.value.maHoaDon || ''}`.trim())
watch(
  () => [tt.value.chuyenKhoan, noiDungCk.value, hd.value.p.phuongThuc],
  async ([ck]) => {
    qrUrl.value = ''
    if (!coQr || !ck || hd.value.p.phuongThuc === 'TIEN_MAT') return
    try {
      qrUrl.value = await QRCode.toDataURL(chuoiVietQR({ bin: NGAN_HANG.bin, soTaiKhoan: NGAN_HANG.soTaiKhoan, soTien: ck, noiDung: noiDungCk.value }), { width: 360, margin: 1 })
    } catch {
      qrUrl.value = ''
    }
  },
  { immediate: true },
)
function chonPhuongThuc(ma) {
  hd.value.p.phuongThuc = ma
  if (ma === 'CHUYEN_KHOAN') {
    hd.value.p.tienMat = ''
    hd.value.p.tienMatTay = false
  }
}

// Tiền mặt khách đưa tự điền đúng số khách cần trả (kết hợp: phần còn lại sau chuyển khoản); nhân viên sửa thì giữ số đã sửa
const tienMatTuDong = computed(() => {
  const p = hd.value.p
  if (p.phuongThuc === 'CHUYEN_KHOAN' || !hd.value.gio.length) return ''
  return Math.max(0, tt.value.phaiTra - (p.phuongThuc === 'KET_HOP' ? Math.min(tt.value.chuyenKhoan, tt.value.phaiTra) : 0))
})
watch(
  () => [hd.value.id, tienMatTuDong.value],
  () => {
    const p = hd.value.p
    if (p === PHU_RONG || p.tienMatTay) return
    p.tienMat = tienMatTuDong.value
  },
  { immediate: true },
)
function nhapTienMat(v) {
  const p = hd.value.p
  p.tienMat = v
  p.tienMatTay = v !== '' && v !== tienMatTuDong.value
}

/* ----- QR chuyển khoản giả lập (backend tắt giả lập thì dùng VietQR) ----- */
const ckGiaLap = ref(null) // { maHoaDon, soTien, daNhan, maGiaoDich, link }
const qrGiaLap = ref('')
const dangTaoQr = ref(false)
let henCk = null
let hoiCk = null
let lanTaoQr = 0
let ckDangMo = null // { id, soTien } đang hiện trên màn hình (tránh nhấp nháy khi taiChoNgam chạy)
function dungHoiCk() {
  clearInterval(hoiCk)
  hoiCk = null
}
function xoaQrGiaLap() {
  dungHoiCk()
  ckGiaLap.value = null
  qrGiaLap.value = ''
  ckDangMo = null
  dangTaoQr.value = false
}
async function taoQrGiaLap() {
  const h = hd.value
  const ck = tt.value.chuyenKhoan
  if (!h.id || !ck || h.p.phuongThuc === 'TIEN_MAT') {
    xoaQrGiaLap()
    return
  }
  // Đã có đúng QR của hóa đơn + số tiền này rồi thì giữ nguyên, không xóa vẽ lại gây nhấp nháy
  if (ckDangMo && ckDangMo.id === h.id && ckDangMo.soTien === ck && ckGiaLap.value && qrGiaLap.value) {
    if (!ckGiaLap.value.daNhan && !hoiCk) hoiCk = setInterval(kiemTraCk, 3000)
    return
  }
  const lan = ++lanTaoQr
  dungHoiCk()
  // Chỉ xóa QR cũ khi đổi sang hóa đơn khác; cùng hóa đơn mà đổi số tiền thì giữ ảnh cũ tới khi ảnh mới sẵn sàng
  if (!ckDangMo || ckDangMo.id !== h.id) {
    ckGiaLap.value = null
    qrGiaLap.value = ''
  }
  dangTaoQr.value = true
  try {
    const d = (await api.post(`/ban-hang/hoa-don-cho/${h.id}/chuyen-khoan`, { soTien: ck })).data
    if (lan !== lanTaoQr || !d?.maHoaDon || hd.value.id !== h.id) return
    // Mở web bằng localhost thì điện thoại không vào được -> dùng IP mạng LAN của máy (backend tự dò)
    const laLocal = ['localhost', '127.0.0.1'].includes(location.hostname)
    const goc = laLocal && d.diaChiLan ? `${location.protocol}//${d.diaChiLan}${location.port ? `:${location.port}` : ''}` : location.origin
    const link = `${goc}/thanh-toan-gia-lap?ma=${encodeURIComponent(d.maHoaDon)}&quay=1`
    const qrMoi = await QRCode.toDataURL(link, { width: 360, margin: 1 })
    if (lan !== lanTaoQr || hd.value.id !== h.id) return
    ckDangMo = { id: h.id, soTien: ck }
    ckGiaLap.value = { ...d, link }
    qrGiaLap.value = qrMoi
    taiTkGiaLap()
    if (d.daNhan) daNhanCk(d)
    else hoiCk = setInterval(kiemTraCk, 3000)
  } catch {
    if (lan === lanTaoQr) {
      ckGiaLap.value = null
      qrGiaLap.value = ''
      ckDangMo = null
    }
  } finally {
    if (lan === lanTaoQr) dangTaoQr.value = false
  }
}
// Tài khoản nhận tiền hiện cạnh mã QR giả lập (máy chủ cấu hình, mặc định là tài khoản mẫu), tải một lần
const tkGiaLap = ref(null)
async function taiTkGiaLap() {
  if (tkGiaLap.value) return
  try {
    const d = (await api.get('/cua-hang/thong-tin-thanh-toan')).data
    if (d?.soTaiKhoan) tkGiaLap.value = d
  } catch {
    // không tải được thì vẫn hiện số tiền và nội dung chuyển khoản
  }
}
// Review: ô chuyển khoản ghi đủ thông tin (ngân hàng, số tài khoản, chủ tài khoản, số tiền, nội dung) cạnh mã QR to hơn
const thongTinCk = computed(() => {
  if (ckGiaLap.value) {
    const tk = tkGiaLap.value
    return {
      nganHang: tk?.nganHang || '', soTaiKhoan: tk?.soTaiKhoan || '', chuTaiKhoan: tk?.tenChuTaiKhoan || '',
      soTien: ckGiaLap.value.soTien, noiDung: ckGiaLap.value.maHoaDon,
    }
  }
  return {
    nganHang: NGAN_HANG.tenNganHang, soTaiKhoan: NGAN_HANG.soTaiKhoan, chuTaiKhoan: NGAN_HANG.chuTaiKhoan,
    soTien: tt.value.chuyenKhoan, noiDung: noiDungCk.value,
  }
})
const moQrTo = ref(false)

/* Màn hình khách hàng (góp ý 25/11): cửa sổ riêng quay về phía khách, hiện hóa đơn ĐANG CHỌN theo bố cục giống màn bán hàng tại quầy
 * nhưng chỉ cho khách xem thông tin chung (ẩn toàn bộ thao tác nhân viên), cập nhật ngay khi nhân viên thay đổi (utils/manHinhKhach.js). */
const hoaDonVuaThanhToan = ref(null) // giữ hóa đơn vừa thanh toán trên màn khách cho tới khi lên đơn mới có sản phẩm
const banChupManKhach = computed(() => {
  const nn = hd.value.p.nguoiNhan
  const diaChiGiao = [nn?.diaChiCuThe, nn?.phuongXa, nn?.tinhThanh].filter(Boolean).join(', ')
  const coQrHien = hd.value.p.phuongThuc !== 'TIEN_MAT' && tt.value.chuyenKhoan > 0 && (ckGiaLap.value ? qrGiaLap.value : (coQr ? qrUrl.value : ''))
  return {
    loai: 'DANG_BAN',
    tenCuaHang: 'FootStyle',
    maHoaDon: hd.value.id ? hd.value.maHoaDon : '',
    tenKhach: hd.value.khach?.hoTen || '',
    sdtKhach: hd.value.khach?.sdt || '',
    giaoHang: !!hd.value.p.giaoHang,
    nguoiNhan: hd.value.p.giaoHang
      ? { hoTen: nn?.hoTen || '', sdt: nn?.sdt || '', diaChi: diaChiGiao }
      : null,
    dong: hd.value.gio.map((d) => ({
      id: d.id,
      ma: d.ma || '',
      ten: d.ten,
      phanLoai: d.phanLoai || '',
      anh: d.anh || '',
      soLuong: Number(d.soLuong) || 0,
      donGia: Number(d.donGia) || 0,
      giaGoc: Number(d.giaGoc) || Number(d.donGia) || 0,
      phanTramGiam: phanTramGiamDong(d),
    })),
    phieu: phieuChon.value && giamPhieu.value ? { ma: phieuChon.value.ma, thongTin: thongTinPhieu(phieuChon.value), giam: giamPhieu.value } : null,
    phuongThuc: { TIEN_MAT: 'Tiền mặt', CHUYEN_KHOAN: 'Chuyển khoản ngân hàng', KET_HOP: 'Tiền mặt + chuyển khoản ngân hàng' }[hd.value.p.phuongThuc] || '',
    tienDon: tienDon.value.dong.map((d) => ({ khoa: d.khoa, nhan: d.nhan, so: d.so, dau: d.dau })),
    tongThanhToan: tt.value.phaiTra,
    qr: coQrHien
      ? {
          anh: coQrHien,
          nganHang: thongTinCk.value.nganHang,
          soTaiKhoan: thongTinCk.value.soTaiKhoan,
          chuTaiKhoan: thongTinCk.value.chuTaiKhoan,
          soTien: thongTinCk.value.soTien,
          noiDung: thongTinCk.value.noiDung,
          daNhan: !!ckGiaLap.value?.daNhan,
          maGiaoDich: ckGiaLap.value?.maGiaoDich || '',
        }
      : null,
  }
})
let chuoiManKhachCuoi = ''
function dayManHinhKhach(b, batBuoc = false) {
  if (!b) return
  const chuoi = JSON.stringify(b)
  if (!batBuoc && chuoi === chuoiManKhachCuoi) return
  chuoiManKhachCuoi = chuoi
  guiManHinhKhach(b)
}
watch(
  banChupManKhach,
  (b) => {
    if (hoaDonVuaThanhToan.value) {
      // Đang hiển thị hóa đơn vừa thanh toán trên màn khách: chỉ chuyển sang đơn mới khi đơn mới đã có sản phẩm
      if (!b.dong.length) return
      hoaDonVuaThanhToan.value = null
    }
    dayManHinhKhach(b)
  },
  { immediate: true },
)
function moManHinhKhach() {
  const cuaSo = moCuaSoManHinhKhach()
  if (!cuaSo) toast.error('Trình duyệt đã chặn cửa sổ bật lên. Hãy cho phép cửa sổ bật lên rồi bấm lại.')
  else dayManHinhKhach(hoaDonVuaThanhToan.value || banChupManKhach.value, true)
}
let huyNgheManKhach = null
async function kiemTraCk() {
  const id = hd.value.id
  if (!ckGiaLap.value || !id) return dungHoiCk()
  try {
    const d = (await api.get(`/ban-hang/hoa-don-cho/${id}/chuyen-khoan`)).data
    if (d?.daNhan && hd.value.id === id) daNhanCk(d)
  } catch {
    // mất kết nối tạm thời: lần sau hỏi lại
  }
}
function daNhanCk(d) {
  dungHoiCk()
  ckGiaLap.value = { ...ckGiaLap.value, daNhan: true, maGiaoDich: d.maGiaoDich }
  hd.value.p.maGiaoDich = d.maGiaoDich || ''
  toast.success(`Đã nhận chuyển khoản ${formatMoney(d.soTien)}.`)
  // Nhận đủ tiền thì tự thanh toán và in luôn (kết hợp mà chưa nhập đủ tiền mặt thì chờ nhân viên bấm)
  if (!lyDoKhongThanhToan.value && !dangGui.value) thanhToan({ tuDong: true })
}
watch(
  [() => hd.value.id, () => tt.value.chuyenKhoan, () => hd.value.p.phuongThuc],
  (moi, cu) => {
    if (cu && moi[0] === cu[0] && moi[1] === cu[1] && moi[2] === cu[2]) return
    clearTimeout(henCk)
    if (!moi[0] || !moi[1] || moi[2] === 'TIEN_MAT') {
      xoaQrGiaLap()
      return
    }
    henCk = setTimeout(taoQrGiaLap, 250)
  },
)
onBeforeUnmount(() => {
  dungHoiCk()
  clearTimeout(henCk)
  clearTimeout(henPhieu)
  huyNgheManKhach?.()
})

const LOI_THIEU_NGUOI_NHAN = 'Vui lòng nhập đủ thông tin người nhận để giao hàng.'
const lyDoKhongThanhToan = computed(() => {
  if (canVaoCa.value) return 'Bạn chưa vào ca.'
  if (!hd.value.gio.length) return 'Hóa đơn chưa có sản phẩm.'
  if (loiPhieu.value) return loiPhieu.value
  if (Object.keys(loiGiao.value).length) return LOI_THIEU_NGUOI_NHAN
  if (tt.value.loi === 'Vui lòng nhập tiền khách đưa.') return ''
  if (tt.value.loi) return tt.value.loi
  if (hd.value.p.phuongThuc !== 'TIEN_MAT' && tt.value.chuyenKhoan > 0) {
    if (dangTaoQr.value) return 'Đang tạo mã QR chuyển khoản, vui lòng chờ giây lát.'
    if (ckGiaLap.value && !ckGiaLap.value.daNhan) {
      return `Chưa nhận được tiền chuyển khoản ${formatMoney(tt.value.chuyenKhoan)}. Chờ khách chuyển xong (màn hình báo "Đã nhận tiền") rồi mới thanh toán.`
    }
    if (!ckGiaLap.value && !hd.value.p.maGiaoDich?.trim()) {
      return `Kiểm tra tài khoản đã nhận ${formatMoney(tt.value.chuyenKhoan)} rồi nhập mã giao dịch ngân hàng trước khi thanh toán.`
    }
  }
  return ''
})
// Dòng nhắc dưới nút Thanh toán: không lặp lại lỗi phiếu (đã hiện ở khung phiếu) và không nhắc sẵn khi thiếu thông tin người nhận
const goiYThanhToan = computed(() => {
  const lyDo = lyDoKhongThanhToan.value
  if (!lyDo || lyDo === LOI_THIEU_NGUOI_NHAN || (loiPhieu.value && lyDo === loiPhieu.value)) return ''
  return lyDo
})
const xacNhan = ref(false)
const dangGui = ref(false)


/* ----- Bấm Thanh toán: kiểm tra lại phiếu giảm giá (cô test case khó 14/11 [00:42–02:57], nhóm góp ý) -----
 * Phiếu có thể đổi giữa lúc đang bán (quản lý sửa / hết hạn / có phiếu mới). KHÔNG tự đổi phiếu sau lưng nhân viên:
 * tải lại danh sách phiếu, có thay đổi thì hỏi "có muốn áp dụng không"; chọn không thì thanh toán như cũ (không phiếu nếu phiếu cũ hết hiệu lực). */
const hoiPhieu = ref(null) // { dong: [chuỗi], nut: [{ nhan, chinh, lam }] }
const dangKiemPhieu = ref(false)

async function kiemTraPhieuTruocKhiThanhToan() {
  const h = hd.value
  let moi
  try {
    moi = (await api.get('/ban-hang/phieu-giam-gia', { params: { idKhachHang: h.khach?.id, tongTien: tienHang.value } })).data
  } catch {
    return null // mất kết nối: máy chủ vẫn kiểm tra lại phiếu khi thanh toán
  }
  if (!Array.isArray(moi)) return null
  const dangDungMa = h.p.maPhieu
  const dangDung = dangDungMa ? (moi.find((p) => p.ma === dangDungMa) || { ma: dangDungMa, soTienGiam: h.p.soTienGiam }) : null
  const conDung = dangDungMa ? moi.find((x) => x.ma === dangDungMa && x.apDungDuoc) : null
  const tot = moi.find((x) => x.apDungDuoc) ?? null
  const giamCu = h.p.soTienGiam != null ? Number(h.p.soTienGiam) : Number(dangDung?.soTienGiam || 0)
  const giamNay = conDung ? Number(conDung.soTienGiam) : 0
  const apDung = (ma) => () => {
    phieus.value = moi
    daTaiPhieu.value = true
    h.p.maPhieu = ma
    const chon = moi.find((p) => p.ma === ma)
    h.p.soTienGiam = chon ? Number(chon.soTienGiam) : 0
    h.p.giuNguyenGiamCu = false
    h.p.khongDungPhieu = !ma // chọn "không dùng phiếu" thì không tự áp lại phiếu nào cho đơn này
  }
  /* Góp ý 23/11 (Task 2.1, 2.2): phiếu đang áp bị sửa / ngừng hoạt động thì popup chỉ 2 nút "Áp dụng" và "Hủy" (bỏ "Giữ phiếu cũ").
   * Áp dụng: lấy thông tin mới nhất của phiếu (mức giảm mới, hoặc phiếu thay thế / không dùng phiếu khi phiếu đã ngừng) rồi thanh toán tiếp.
   * Hủy: dừng thanh toán, về màn bán hàng; phiếu đã ngừng thì gỡ khỏi đơn, tính lại tiền như chưa áp mã - nhân viên bấm icon ★
   * cạnh ô phiếu để tự chọn phiếu tốt nhất còn hiệu lực. Cùng cách với trang thanh toán online (CheckoutView.kiemTraTruocKhiDat). */
  const goPhieu = () => {
    phieus.value = moi
    daTaiPhieu.value = true
    h.p.maPhieu = ''
    h.p.soTienGiam = null
    h.p.giuNguyenGiamCu = false
    h.p.khongDungPhieu = true // không tự áp lại: nhân viên tự bấm icon chọn phiếu tốt nhất
  }
  if (dangDungMa && !conDung) {
    const lyDo = moi.find((x) => x.ma === dangDungMa)?.lyDo || 'phiếu đã hết hạn, hết lượt hoặc bị ngừng hoạt động'
    return {
      dong: tot
        ? [`Phiếu ${dangDungMa} không còn dùng được (${lyDo}).`, `Áp dụng phiếu ${tot.ma} (giảm ${formatMoney(tot.soTienGiam)}) để thanh toán tiếp?`]
        : [`Phiếu ${dangDungMa} không còn dùng được (${lyDo}).`, 'Áp dụng để thanh toán không dùng phiếu?'],
      nut: [
        { nhan: 'Áp dụng', chinh: true, lam: apDung(tot ? tot.ma : '') },
        { nhan: 'Hủy', quayLai: true, lam: goPhieu },
      ],
    }
  }
  // Phiếu đang dùng bị sửa giá trị: ưu tiên hỏi trước khi so với phiếu khác
  if (dangDungMa && conDung && giamNay !== giamCu && !h.p.giuNguyenGiamCu) {
    return {
      dong: [`Phiếu ${dangDungMa} vừa đổi mức giảm: ${formatMoney(giamCu)} → ${formatMoney(giamNay)}. Áp dụng mức giảm mới để thanh toán tiếp?`],
      nut: [
        {
          nhan: 'Áp dụng',
          chinh: true,
          lam: () => {
            phieus.value = moi
            daTaiPhieu.value = true
            h.p.maPhieu = dangDungMa
            h.p.soTienGiam = giamNay
            h.p.giuNguyenGiamCu = false
          },
        },
        { nhan: 'Hủy', quayLai: true, lam: () => {} },
      ],
    }
  }
  if (tot && tot.ma !== dangDungMa && Number(tot.soTienGiam) > (conDung ? giamNay : giamCu)) {
    return {
      dong: [
        dangDungMa
          ? `Vừa có phiếu ${tot.ma} giảm ${formatMoney(tot.soTienGiam)}, nhiều hơn phiếu ${dangDungMa} đang áp (${formatMoney(conDung ? giamNay : giamCu)}). Có muốn áp dụng không?`
          : `Vừa có phiếu ${tot.ma} giảm ${formatMoney(tot.soTienGiam)} cho đơn này. Có muốn áp dụng không?`,
      ],
      nut: [
        { nhan: `Áp dụng ${tot.ma}`, chinh: true, lam: apDung(tot.ma) },
        { nhan: dangDungMa ? `Giữ phiếu ${dangDungMa}` : 'Không dùng phiếu', lam: apDung(dangDungMa ?? '') },
      ],
    }
  }
  phieus.value = moi
  daTaiPhieu.value = true
  return null
}

async function chonTrongHoiPhieu(n) {
  hoiPhieu.value = null
  n.lam()
  if (n.quayLai) return // "Quay lại": chỉ đóng hộp thoại, ở lại màn bán hàng
  await nextTick() // tiền mặt khách đưa tự theo số phải trả mới
  if (lyDoKhongThanhToan.value) {
    toast.error(lyDoKhongThanhToan.value)
    return
  }
  xacNhan.value = true // mở hộp xác nhận để nhân viên thấy số tiền theo phiếu vừa chọn
}

function goPhieuDangAp() {
  hd.value.p.maPhieu = ''
  hd.value.p.soTienGiam = null
  hd.value.p.giuNguyenGiamCu = false
  hd.value.p.khongDungPhieu = true
}

async function moXacNhan() {
  if (hd.value.p.giaoHang) daChamGiao.value = true
  // Phiếu đang áp không còn dùng được (bị hủy / sửa / hết lượt / đơn không đủ điều kiện): không chặn ở đây mà xuống bước kiểm tra
  // phiếu bên dưới để hỏi nhân viên (áp phiếu khác nếu có, hoặc thanh toán không dùng phiếu)
  const chiVuongPhieu = Boolean(loiPhieu.value) && lyDoKhongThanhToan.value === loiPhieu.value
  if (lyDoKhongThanhToan.value && !chiVuongPhieu) {
    toast.error(lyDoKhongThanhToan.value)
    if (canVaoCa.value) moCa.value = true
    return
  }
  // Đợt giảm giá đổi sau khi đã thêm vào giỏ: KHÔNG hỏi lại lúc bấm Thanh toán (góp ý 19/11), mỗi dòng giữ giá lúc thêm
  if (dangKiemPhieu.value) return
  dangKiemPhieu.value = true
  try {
    const hoi = await kiemTraPhieuTruocKhiThanhToan()
    if (hoi) {
      hoiPhieu.value = hoi
      return
    }
  } finally {
    dangKiemPhieu.value = false
  }
  if (loiPhieu.value) {
    // Không tải lại được danh sách phiếu mà phiếu đang áp vẫn báo không dùng được: hỏi bỏ phiếu để thanh toán tiếp
    hoiPhieu.value = {
      dong: [loiPhieu.value, 'Áp dụng để thanh toán không dùng phiếu?'],
      nut: [
        { nhan: 'Áp dụng', chinh: true, lam: () => goPhieuDangAp() },
        // Hủy: về màn bán hàng; phiếu không còn dùng được nên gỡ khỏi đơn (như Task 2.2)
        { nhan: 'Hủy', quayLai: true, lam: () => goPhieuDangAp() },
      ],
    }
    return
  }
  xacNhan.value = true
}

/* ----- In hóa đơn vừa bán (dùng mẫu in của trang Hóa đơn) ----- */
// Cửa sổ in phải mở ngay lúc người dùng bấm "Thanh toán" (trước khi chờ máy chủ) thì trình duyệt mới không chặn; có lỗi thì đóng lại.
function moCuaSoIn() {
  return window.open('', '_blank', 'width=820,height=900')
}
// Khách quét mã chuyển khoản xong thì thanh toán tự chạy, không có cú bấm nào nên trình duyệt chặn cửa sổ mới: in qua khung ẩn trong trang
function moKhungIn() {
  const khung = document.createElement('iframe')
  khung.setAttribute('aria-hidden', 'true')
  khung.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0'
  document.body.appendChild(khung)
  return khung.contentWindow
}
function dongCuaSoIn(w) {
  if (w.frameElement) w.frameElement.remove()
  else w.close()
}

async function inVaoCuaSo(id, w) {
  const ct = (await api.get(`/hoa-don/${id}`)).data
  const qr = await QRCode.toDataURL(String(ct.hoaDon.maHoaDon), { width: 240, margin: 1 })
  w.document.write(taoHtmlHoaDon({ hd: ct.hoaDon, khach: ct.khachHang, giao: ct.giaoHang, sanPham: ct.sanPham, daThanhToan: ct.daThanhToan, qrUrl: qr, goc: location.origin }))
  w.document.close()
  // Khung ẩn: in xong thì gỡ khỏi trang
  if (w.frameElement) w.addEventListener('afterprint', () => setTimeout(() => dongCuaSoIn(w)))
}

async function thanhToan({ tuDong = false } = {}) {
  if (dangGui.value) return
  dangGui.value = true
  const h = hd.value
  const p = h.p
  const tienMatGui =
    p.phuongThuc === 'CHUYEN_KHOAN'
      ? 0
      : p.tienMat !== '' && p.tienMat !== null && p.tienMat !== undefined
        ? tt.value.tienMat
        : Math.max(0, tt.value.phaiTra - (p.phuongThuc === 'KET_HOP' ? tt.value.chuyenKhoan : 0))
  const cuaSoIn = tuDong ? moKhungIn() : moCuaSoIn()
  try {
    const res = await api.post(`/ban-hang/hoa-don-cho/${h.id}/thanh-toan`, {
      maPhieu: p.maPhieu || null,
      soTienGiam: p.maPhieu ? giamPhieu.value : null,
      giuNguyenGiamCu: p.giuNguyenGiamCu || false,
      ghiChu: p.ghiChu?.trim() || null,
      tienMat: tienMatGui,
      chuyenKhoan: tt.value.chuyenKhoan,
      maGiaoDich: p.phuongThuc === 'TIEN_MAT' ? null : p.maGiaoDich?.trim() || null,
      giaoHang: p.giaoHang
        ? {
            hoTen: p.nguoiNhan.hoTen.trim(),
            sdt: p.nguoiNhan.sdt.trim(),
            diaChi: p.nguoiNhan.diaChiCuThe.trim(),
            tinhThanh: p.nguoiNhan.tinhThanh,
            phuongXa: p.nguoiNhan.phuongXa,
            phiVanChuyen: null, // null: máy chủ tự tính theo địa chỉ, đạt ngưỡng thì miễn phí
          }
        : null,
    })
    xacNhan.value = false
    // Chụp lại hóa đơn vừa thanh toán để gửi ngay sang màn hình khách hàng cho khách xem lại
    const maHdXong = res.data?.maHoaDon || h.maHoaDon
    const bienLaiKhach = {
      ...banChupManKhach.value,
      loai: 'HOA_DON_HOAN_TAT',
      idHoaDon: res.data?.id ?? h.id,
      maHoaDon: maHdXong,
      thoiGian: res.data?.ngayCapNhat || new Date().toISOString(),
      tenNhanVien: auth.trangThai.nguoiDung?.hoTen || '',
      tienMat: tienMatGui,
      chuyenKhoan: tt.value.chuyenKhoan,
      tienThua: tt.value.tienThua,
      maGiaoDich: p.phuongThuc === 'TIEN_MAT' ? '' : (p.maGiaoDich?.trim() || ckGiaLap.value?.maGiaoDich || ''),
      ghiChu: p.ghiChu?.trim() || '',
      qr: null,
      qrHoaDon: '',
    }
    hoaDonVuaThanhToan.value = bienLaiKhach
    dayManHinhKhach(bienLaiKhach, true)
    if (maHdXong) {
      QRCode.toDataURL(String(maHdXong), { width: 180, margin: 1 })
        .then((qrImg) => {
          const capNhat = { ...bienLaiKhach, qrHoaDon: qrImg }
          if (hoaDonVuaThanhToan.value?.maHoaDon === maHdXong) hoaDonVuaThanhToan.value = capNhat
          dayManHinhKhach(capNhat, true)
        })
        .catch(() => {})
    }
    xoaQrGiaLap()
    const i = dsCho.value.findIndex((x) => x.id === h.id)
    if (i >= 0) dsCho.value.splice(i, 1)
    delete phu[h.id]
    dangChon.value = dsCho.value[Math.max(0, i - 1)]?.id ?? null
    giaoCa.taiLai()
    timSp.value?.taiLai()
    // Thanh toán xong: tự in hóa đơn và chuyển thẳng sang trang chi tiết, không hỏi lại
    if (cuaSoIn) {
      inVaoCuaSo(res.data.id, cuaSoIn).catch(() => {
        dongCuaSoIn(cuaSoIn)
        toast.error('Không in được hóa đơn. Vào trang chi tiết để in lại.')
      })
    } else {
      toast.error('Trình duyệt đã chặn cửa sổ in. Vào trang chi tiết để in lại.')
    }
    router.push(`/hoa-don/${res.data.id}`)
  } catch (e) {
    if (cuaSoIn) dongCuaSoIn(cuaSoIn)
    xacNhan.value = false
    if (e.code === 'CHUA_NHAN_CA' || e.code === 'CA_CU_CHUA_GIAO') {
      toast.error(e.message)
      await giaoCa.taiLai()
      moCa.value = true
    } else if (e.code === 'PHIEU_KHONG_HOP_LE') {
      toast.error(e.message)
      taiPhieu()
    } else if (e.code === 'PHIEU_THAY_DOI') {
      const ct = e.chiTiet || {}
      hoiPhieu.value = {
        dong: [`Phiếu ${ct.maPhieu || p.maPhieu} vừa đổi mức giảm: ${formatMoney(ct.soTienGiamCu || giamPhieu.value)} → ${formatMoney(ct.soTienGiamMoi)}. Áp dụng mức giảm mới để thanh toán tiếp?`],
        // Góp ý 23/11: chỉ 2 nút Áp dụng / Hủy (bỏ "giữ nguyên mức cũ"); Hủy = về màn bán hàng
        nut: [
          {
            nhan: 'Áp dụng',
            chinh: true,
            lam: () => {
              p.soTienGiam = ct.soTienGiamMoi
              p.giuNguyenGiamCu = false
              xacNhan.value = true
            },
          },
          { nhan: 'Hủy', quayLai: true, lam: () => {} },
        ],
      }
    } else {
      baoLoiCho(e, 'Thanh toán không thành công.')
    }
  } finally {
    dangGui.value = false
  }
}

/* ----- Ca làm việc ----- */
const moCa = ref(false)
onMounted(async () => {
  window.addEventListener('keydown', phimTat)
  huyNgheManKhach = ngheLenhTuManKhach((lenh) => {
    if (!lenh?.loai) return
    if (lenh.loai === 'YEU_CAU_DONG_BO') {
      dayManHinhKhach(hoaDonVuaThanhToan.value || banChupManKhach.value, true)
    } else if (lenh.loai === 'DONG_HOA_DON_HOAN_TAT') {
      hoaDonVuaThanhToan.value = null
      dayManHinhKhach(banChupManKhach.value, true)
    }
  })
  if (!giaoCa.trangThai.daTai) await giaoCa.taiLai()
  await taiHoaDonCho()
})
onBeforeUnmount(() => window.removeEventListener('keydown', phimTat))
function phimTat(e) {
  if (e.key === 'F2') {
    e.preventDefault()
    if (canVaoCa.value) return // chưa vào ca: không mở bảng chọn sản phẩm (góp ý 21/11)
    if (moChonSp.value) timSp.value?.focusTim()
    else moChonSp.value = true
  } else if (e.key === 'F9') {
    e.preventDefault()
    moXacNhan()
  }
}
const soLuongTab = (h) => tongSoLuong(h.items)
</script>

<template>
  <div class="ad-page bh">
    <div v-if="giaoCa.trangThai.daTai && canVaoCa" class="bh-chua-ca" role="alert">
      <i class="bi bi-exclamation-circle" aria-hidden="true"></i>
      <span>
        Bạn chưa vào ca nên mới chỉ xem được. Vui lòng <b>vào ca</b> (nhập tiền đầu ca) trước khi bán hàng.
      </span>
      <button type="button" class="ad-btn ad-btn-primary ad-btn-sm" @click="moCa = true">Vào ca</button>
    </div>
    <!-- Quá giờ kết thúc ca: nhắc giao ca để người ca sau vào được (cửa hàng một két tiền) -->
    <div v-else-if="giaoCa.quaGioCa.value" class="bh-chua-ca bh-qua-gio" role="alert" data-testid="bh-qua-gio">
      <i class="bi bi-alarm" aria-hidden="true"></i>
      <span v-if="giaoCa.quaGioCa.value.caCu">Ca {{ giaoCa.trangThai.dangMo.maGiaoCa }} nhận từ hôm trước chưa giao. Vui lòng <b>giao ca</b> rồi vào ca mới.</span>
      <span v-else>{{ giaoCa.quaGioCa.value.tenCa }} đã hết lúc {{ giaoCa.quaGioCa.value.ketThuc }} (quá {{ giaoCa.quaGioCa.value.phut }} phút). Vui lòng <b>giao ca</b> trước khi về để người ca sau vào ca được.</span>
      <button type="button" class="ad-btn ad-btn-primary ad-btn-sm" @click="moCa = true">Giao ca</button>
    </div>

    <div class="bh-luoi">
      <!-- Trái: hóa đơn chờ + giỏ hàng -->
      <div class="bh-trai">
        <!-- Hóa đơn chờ -->
        <section class="ad-card bh-khoi-cho">
          <div class="bh-cho-dau">
            <button type="button" class="ad-btn ad-btn-sm" data-testid="bh-them-hd" :disabled="canVaoCa || dsCho.length >= SO_HOA_DON_CHO_TOI_DA" :title="canVaoCa ? 'Bạn chưa vào ca' : ''" @click="themHoaDon">
              <i class="bi bi-plus-lg" aria-hidden="true"></i> Thêm hóa đơn chờ
            </button>
            <!-- Review: bỏ bớt chữ hướng dẫn nhỏ (phím tắt F2 / F9 vẫn dùng được, ghi trong chú thích của nút) -->
          </div>
          <div class="bh-tabs" role="tablist" aria-label="Hóa đơn chờ">
            <div v-for="h in dsCho" :key="h.id" class="bh-tab" :class="{ active: h.id === dangChon }">
              <button type="button" role="tab" :aria-selected="h.id === dangChon" class="bh-tab-ten" @click="dangChon = h.id">
                <i class="bi bi-receipt" aria-hidden="true"></i> {{ h.maHoaDon }}
                <span v-if="soLuongTab(h)" class="bh-tab-so">{{ soLuongTab(h) }}</span>
              </button>
              <button type="button" class="bh-tab-xoa" :aria-label="`Hủy ${h.maHoaDon}`" title="Hủy hóa đơn chờ" @click="hoiXoaHoaDon(h)"><i class="bi bi-x" aria-hidden="true"></i></button>
            </div>
          </div>
        </section>

        <section class="ad-card">
          <header class="ad-list-head bh-gio-dau">
            <div class="ad-card-head">
              <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-cart3"></i></span>
              <h2 class="ad-card-title">Giỏ hàng</h2>
              <span class="ad-pill ad-pill-blue">{{ tongSoLuong(hd.gio) }} sản phẩm</span>
            </div>
            <div class="bh-gio-cong-cu">
              <!-- Góp ý 21/11: chưa vào ca thì khóa hẳn nút quét / chọn sản phẩm (trước đây vẫn bấm được, thêm mới báo lỗi) -->
              <button type="button" class="ad-btn" :title="canVaoCa ? 'Bạn chưa vào ca' : 'Quét bằng camera'" :disabled="canVaoCa" @click="moCamera = true"><i class="bi bi-camera" aria-hidden="true"></i></button>
              <button type="button" class="ad-btn" title="Màn hình khách hàng" aria-label="Mở màn hình khách hàng" data-testid="bh-man-hinh-khach" @click="moManHinhKhach"><i class="bi bi-display" aria-hidden="true"></i></button>
              <button type="button" class="ad-btn ad-btn-primary" data-testid="bh-chon-sp" :title="canVaoCa ? 'Bạn chưa vào ca' : 'Chọn sản phẩm (F2)'" :disabled="canVaoCa" @click="moChonSp = true">
                <i class="bi bi-plus-circle" aria-hidden="true"></i> Chọn sản phẩm
              </button>
            </div>
          </header>

          <div v-if="hd.coGiaDoi && hd.gio.length" class="bh-gia-doi-banner" role="status" data-testid="bh-gia-doi-banner">
            <i class="bi bi-tag-fill" aria-hidden="true"></i>
            <span>Giá bán hoặc đợt giảm giá của một số sản phẩm trong giỏ vừa thay đổi. Bạn có thể áp dụng giá mới cho hóa đơn này.</span>
            <button type="button" class="ad-btn ad-btn-sm ad-btn-primary" :disabled="dangLam || canVaoCa" data-testid="bh-cap-nhat-gia" @click="capNhatGiaGio">
              Cập nhật giá mới
            </button>
          </div>

          <div class="ad-table-wrap">
            <div class="ad-table-scroll">
              <table class="ad-table bh-gio">
                <thead>
                  <tr>
                    <th class="ad-col-stt">STT</th>
                    <th class="text-center bh-cot-anh">Ảnh</th>
                    <th>Sản phẩm</th>
                    <th>Phân loại</th>
                    <th>Đơn giá</th>
                    <th class="text-center">Số lượng</th>
                    <th>Thành tiền</th>
                    <th class="text-center bh-cot-thao-tac">Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-if="!hd.gio.length">
                    <td colspan="8">
                      <div class="ad-empty">
                        <i class="bi bi-cart" aria-hidden="true"></i>
                        <strong>Chưa có sản phẩm</strong>
                        <span>Bấm "Chọn sản phẩm" hoặc quét mã để thêm vào hóa đơn.</span>
                      </div>
                    </td>
                  </tr>
                  <tr v-for="(d, i) in hd.gio" :key="d.id">
                    <td class="ad-col-stt">{{ i + 1 }}</td>
                    <td class="text-center">
                      <span class="bh-dong-anh">
                        <img v-if="d.anh" :src="d.anh" :alt="d.ten" /><i v-else class="bi bi-image" aria-hidden="true"></i>
                        <span v-if="dangGiamTheoDot(d)" class="bh-giam-anh" data-testid="bh-dong-giam">-{{ formatPhanTram(phanTramGiamDong(d)) }}</span>
                      </span>
                    </td>
                    <td class="bh-cot-ten">
                      <span class="fw-semibold d-block">{{ d.ten }}</span>
                      <small class="ad-code">{{ d.ma }}</small>
                    </td>
                    <td class="text-muted">{{ d.phanLoai || '—' }}</td>
                    <td class="ad-nowrap">
                      <div class="fw-medium">{{ formatMoney(d.donGia) }}</div>
                      <small v-if="dangGiamTheoDot(d)" class="text-muted"><s>{{ formatMoney(d.giaGoc) }}</s></small>
                      <!-- Góp ý 21/11: giá đổi khi đang lên đơn thì chữ đỏ "giá cũ → giá mới" (chỉ số tiền) ở dòng giá mới -->
                      <small v-if="chuGiaDoi(d)" class="text-danger d-block fw-semibold" data-testid="bh-gia-doi">{{ chuGiaDoi(d) }}</small>
                    </td>
                    <td class="text-center">
                      <div class="bh-cot-sl">
                        <div class="bh-sl">
                          <button type="button" :aria-label="`Giảm số lượng ${d.ten}`" :disabled="d.soLuong <= 1" @click="doiSl(d, d.soLuong - 1)"><i class="bi bi-dash"></i></button>
                          <input :value="d.soLuong" type="number" min="1" :max="toiDaDong(d)" :disabled="dangLam" :aria-label="`Số lượng ${d.ten}`" @change="nhapSlDong(d, $event.target)" />
                          <!-- Dòng giữ giá cũ (giá đã đổi): ẩn nút +, muốn thêm thì chọn lại sản phẩm để thêm dòng theo giá mới -->
                          <button v-if="!d.giaDoi" type="button" :aria-label="`Tăng số lượng ${d.ten}`" :disabled="dangLam || hetKhoBienThe(d)" @click="doiSl(d, d.soLuong + 1)"><i class="bi bi-plus"></i></button>
                        </div>
                        <!-- Nhiều dòng cùng biến thể (khác giá / khác đợt) dùng chung một tồn kho: bỏ chữ để không dòng nào cũng lặp cùng một số -->
                        <small v-if="!trungBienThe(d)" class="text-muted">Kho còn {{ d.tonKho }}</small>
                      </div>
                    </td>
                    <td class="fw-semibold ad-nowrap bh-thanh-tien">{{ formatMoney(d.donGia * d.soLuong) }}</td>
                    <td class="text-center">
                      <button type="button" class="ad-icon-btn is-danger" :aria-label="`Bỏ ${d.ten} khỏi hóa đơn`" title="Bỏ khỏi hóa đơn" @click="dongSapBo = d"><i class="bi bi-trash" aria-hidden="true"></i></button>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <!-- Giao hàng (bật ở "Thông tin đơn hàng"): người nhận + địa chỉ theo Tỉnh/Thành -> Phường/Xã, phí tính theo tỉnh -->
        <section v-if="hd.p.giaoHang" class="ad-card bh-khoi-giao" data-testid="bh-khoi-giao">
          <div class="bh-tieu-de-hang">
            <h3 class="bh-tieu-de m-0"><i class="bi bi-truck" aria-hidden="true"></i> Thông tin giao hàng</h3>
            <div class="bh-giao-actions">
              <button
                type="button"
                class="ad-btn ad-btn-sm bh-btn-dc"
                title="Quản lý sổ địa chỉ của khách hàng"
                data-testid="bh-btn-dc-cu"
                @click="moChonDiaChiCu"
              >
                <i class="bi bi-geo-alt-fill text-primary" aria-hidden="true"></i>
                <span>Địa chỉ khách hàng</span>
              </button>
              <VanChuyenLogo :ten="DON_VI_VAN_CHUYEN" />
            </div>
          </div>
          <div class="row g-2">
            <div class="col-md-6">
              <label class="ad-label" for="bh-nn-ten">Người nhận <span class="ad-required">*</span></label>
              <input id="bh-nn-ten" v-model="hd.p.nguoiNhan.hoTen" type="text" class="form-control ad-control" :class="{ 'is-invalid': daChamGiao && loiGiao.hoTen }" maxlength="255" placeholder="Họ tên người nhận" />
              <p v-if="daChamGiao && loiGiao.hoTen" class="ad-error">{{ loiGiao.hoTen }}</p>
            </div>
            <div class="col-md-6">
              <label class="ad-label" for="bh-nn-sdt">Số điện thoại <span class="ad-required">*</span></label>
              <input id="bh-nn-sdt" :value="hd.p.nguoiNhan.sdt" type="tel" inputmode="numeric" class="form-control ad-control" :class="{ 'is-invalid': (daChamGiao || daChamSdtNhan) && loiGiao.sdt }" maxlength="10" placeholder="Nhập số điện thoại" @input="nhapSdtNhan" @blur="daChamSdtNhan = true" />
              <p v-if="(daChamGiao || daChamSdtNhan) && loiGiao.sdt" class="ad-error">{{ loiGiao.sdt }}</p>
            </div>
            <DiaChiHanhChinhSelect
              v-model:tinh-thanh="hd.p.nguoiNhan.tinhThanh"
              v-model:phuong-xa="hd.p.nguoiNhan.phuongXa"
              id-prefix="bh-nn"
              col-class="col-md-6"
              select-class="ad-control"
              label-class="ad-label"
              required
              :error-tinh="daChamGiao ? loiGiao.tinhThanh || '' : ''"
              :error-phuong="daChamGiao ? loiGiao.phuongXa || '' : ''"
            />
            <div class="col-12">
              <label class="ad-label" for="bh-nn-dc">Địa chỉ cụ thể <span class="ad-required">*</span></label>
              <input id="bh-nn-dc" v-model="hd.p.nguoiNhan.diaChiCuThe" type="text" class="form-control ad-control" :class="{ 'is-invalid': daChamGiao && loiGiao.diaChiCuThe }" maxlength="255" placeholder="Số nhà, tên ngõ / đường" />
              <p v-if="daChamGiao && loiGiao.diaChiCuThe" class="ad-error">{{ loiGiao.diaChiCuThe }}</p>
            </div>
          </div>
        </section>
      </div>

      <!-- Phải: khách, phiếu, thanh toán -->
      <aside class="bh-phai">
        <section class="ad-card bh-khoi">
          <h3 class="bh-tieu-de"><i class="bi bi-person" aria-hidden="true"></i> Khách hàng</h3>
          <ChonKhach :khach="hd.khach" @chon="chonKhach" />
        </section>

        <section class="ad-card bh-khoi">
          <div class="bh-tieu-de-hang">
            <h3 class="bh-tieu-de m-0"><i class="bi bi-receipt-cutoff" aria-hidden="true"></i> Thông tin đơn hàng</h3>
            <label class="bh-cong-tac" title="Giao hàng cho khách">
              <span>Giao hàng</span>
              <input type="checkbox" role="switch" class="bh-cong-tac-o" :checked="hd.p.giaoHang" data-testid="bh-giao-hang" @change="batGiaoHang($event.target.checked)" />
              <span class="bh-cong-tac-ray" aria-hidden="true"><span class="bh-cong-tac-nut"></span></span>
            </label>
          </div>

          <!-- Phiếu giảm giá: đơn chưa có phiếu thì tự áp phiếu giảm nhiều nhất; đã có phiếu thì giữ nguyên, có phiếu tốt hơn thì hiện nút nhỏ "Đổi phiếu tốt nhất".
               Dòng ghi chú bên dưới báo mua thêm bao nhiêu thì được phiếu mới giảm nhiều hơn. -->
          <div id="bh-phieu" class="bh-phieu-ap" :class="{ 'is-trong': !(phieuChon && giamPhieu), 'co-nut-doi': phieuTotHon }" data-testid="bh-phieu-ap-dung">
            <i class="bi bi-ticket-perforated" aria-hidden="true"></i>
            <span class="bh-phieu-ap-chu" :title="phieuChon && giamPhieu ? phieuChon.ten : ''">
              <template v-if="phieuChon && giamPhieu">
                Đang áp dụng phiếu <b>{{ phieuChon.ma }}</b> <span class="bh-lien">(giảm <b>{{ formatMoney(giamPhieu) }}</b>)</span>
                <span v-if="!phieuTotHon" class="bh-phieu-tot">Tốt nhất</span>
                <!-- Góp ý 25/11: đủ thông tin phiếu, ghi ngay trong khung (không để dòng riêng bên dưới) -->
                <small class="bh-phieu-thong-tin" data-testid="bh-phieu-thong-tin"><template v-for="(t, i) in thongTinPhieu(phieuChon).split(' · ')" :key="i">{{ i ? ' · ' : '' }}<span class="bh-lien">{{ t }}</span></template></small>
              </template>
              <template v-else-if="!hd.gio.length">Phiếu giảm giá: chưa có sản phẩm</template>
              <template v-else-if="dangTaiPhieu && !phieus.length">Đang tìm phiếu giảm giá…</template>
              <template v-else-if="phieuTotHon">Đơn chưa áp phiếu giảm giá</template>
              <template v-else>Không có phiếu dùng được cho đơn này</template>
            </span>
            <button
              v-if="phieuTotHon"
              type="button"
              class="bh-phieu-doi"
              :disabled="canVaoCa"
              :title="`${phieuChon && giamPhieu ? 'Đổi' : 'Áp'} phiếu tốt nhất: ${phieuTotHon.ma} (giảm ${formatMoney(phieuTotHon.soTienGiam)})`"
              :aria-label="`${phieuChon && giamPhieu ? 'Đổi' : 'Áp'} phiếu tốt nhất ${phieuTotHon.ma}`"
              data-testid="bh-doi-phieu-tot"
              @click="doiPhieuTotNhat"
            >
              <i class="bi bi-stars" aria-hidden="true"></i>
            </button>
          </div>
          <p v-if="goiYPhieu" class="bh-goi-y-ngan" data-testid="bh-goi-y-ngan">
            <i class="bi bi-lightbulb" aria-hidden="true"></i>
            Mua thêm <b>{{ formatMoney(goiYPhieu.canThem) }}</b>
            <template v-if="goiYPhieu.sanPham"> (thêm <b>{{ goiYPhieu.sanPham.soLuong }} sản phẩm</b> {{ goiYPhieu.sanPham.ten }} là đủ)</template>
            để dùng phiếu {{ goiYPhieu.ma }} (giảm {{ formatMoney(goiYPhieu.giam) }})
          </p>
          <p v-if="loiPhieu" class="ad-error mb-0">{{ loiPhieu }}</p>

          <!-- Cùng các dòng với giỏ hàng / thanh toán online / chi tiết hóa đơn: Tổng tiền hàng (giá gốc) - đợt - phiếu + phí giao = tổng -->
          <dl class="bh-tong bh-tong-don">
            <div v-for="d in tienDon.dong" :key="d.khoa" :data-dong="d.khoa" :class="{
              'bh-dong-ship': d.khoa === 'phi-van-chuyen',
              'bh-phai-tra': d.khoa === 'tong-thanh-toan',
            }" :data-testid="d.khoa === 'phi-van-chuyen' ? 'bh-phi-ship' : undefined">
              <dt>
                <VanChuyenLogo v-if="d.khoa === 'phi-van-chuyen'" :ten="DON_VI_VAN_CHUYEN" class="bh-ghn" />
                {{ d.nhan }}<template v-if="d.khoa === 'tong-tien-hang'"> ({{ tongSoLuong(hd.gio) }} sản phẩm)</template><template v-if="d.ma"> ({{ d.ma }})</template>:
              </dt>
              <dd v-if="d.khoa === 'phi-van-chuyen' && mienPhiShip" class="bh-mien-phi-ship" data-testid="bh-mien-phi-ship" :title="`Đơn từ ${formatMoney(caiDatShip.mienPhiTu)} được miễn phí vận chuyển`">Miễn phí</dd>
              <dd v-else-if="d.khoa === 'phi-van-chuyen'" :class="{ 'bh-phi-ship-mo': d.so === null, 'bh-mien-phi-ship': d.so === 0 }" :title="soKmShip ? `Khoảng ${soKmShip} km từ cửa hàng (theo bản đồ)` : undefined">
                {{ chuPhiShip }}
              </dd>
              <dd v-else-if="d.khoa === 'phieu'" class="bh-tien-giam">{{ d.so ? `-${formatMoney(d.so)}` : 'Không dùng phiếu' }}</dd>
              <dd v-else :class="{ 'bh-tien-giam-dot': d.dau === '-' }">{{ d.dau === '-' ? '-' : '' }}{{ formatMoney(d.so) }}</dd>
            </div>
          </dl>

          <fieldset class="bh-pt">
            <legend class="bh-nhan-muc">Hình thức thanh toán</legend>
            <div v-for="p in PHUONG_THUC" :key="p.ma" class="form-check form-check-inline">
              <input :id="`bh-pt-${p.ma}`" class="form-check-input" type="radio" name="bh-pt" :value="p.ma" :checked="hd.p.phuongThuc === p.ma" @change="chonPhuongThuc(p.ma)" />
              <label class="form-check-label" :for="`bh-pt-${p.ma}`">{{ p.ten }}</label>
            </div>
          </fieldset>

          <div v-if="hd.p.phuongThuc === 'KET_HOP'" class="mt-2">
            <label class="bh-nhan-muc" for="bh-ck">Tiền chuyển khoản</label>
            <MoneyInput id="bh-ck" v-model="hd.p.chuyenKhoan" aria-label="Số tiền chuyển khoản" placeholder="Số tiền khách chuyển khoản" />
          </div>
          <div v-if="hd.p.phuongThuc !== 'CHUYEN_KHOAN'" class="mt-2">
            <label class="bh-nhan-muc" for="bh-tien-mat">Tiền mặt khách đưa</label>
            <MoneyInput id="bh-tien-mat" :model-value="hd.p.tienMat" aria-label="Tiền khách đưa" placeholder="Tự điền bằng số tiền khách cần trả" @update:model-value="nhapTienMat" />
          </div>
          <!-- QR chuyển khoản (giả lập) -->
          <!-- QR chuyển khoản: mã QR to ở trên, dưới là đủ thông tin chuyển khoản; bấm mã QR để phóng to cho khách quét -->
          <div v-if="hd.p.phuongThuc !== 'TIEN_MAT' && tt.chuyenKhoan > 0 && (ckGiaLap || coQr)" class="bh-qr" :data-testid="ckGiaLap ? 'bh-qr-gia-lap' : 'bh-qr-vietqr'">
            <button v-if="ckGiaLap ? qrGiaLap : qrUrl" type="button" class="bh-qr-anh" title="Bấm để phóng to mã QR" @click="moQrTo = true">
              <img :src="ckGiaLap ? qrGiaLap : qrUrl" :alt="`Mã QR chuyển khoản ${formatMoney(thongTinCk.soTien)}`" width="210" height="210" />
              <span class="bh-qr-phong"><i class="bi bi-arrows-fullscreen" aria-hidden="true"></i> Phóng to</span>
            </button>
            <p class="bh-qr-tieu-de">Quét mã để chuyển khoản</p>
            <dl class="bh-qr-tt" data-testid="bh-qr-thong-tin">
              <div v-if="thongTinCk.nganHang"><dt>Ngân hàng</dt><dd>{{ thongTinCk.nganHang }}</dd></div>
              <div v-if="thongTinCk.soTaiKhoan"><dt>Số tài khoản</dt><dd class="bh-qr-stk">{{ thongTinCk.soTaiKhoan }}</dd></div>
              <div v-if="thongTinCk.chuTaiKhoan"><dt>Chủ tài khoản</dt><dd>{{ thongTinCk.chuTaiKhoan }}</dd></div>
              <div><dt>Số tiền</dt><dd class="bh-qr-tien">{{ formatMoney(thongTinCk.soTien) }}</dd></div>
              <div><dt>Nội dung</dt><dd class="fw-bold">{{ thongTinCk.noiDung }}</dd></div>
            </dl>
            <!-- Đủ thông tin sản phẩm của hóa đơn đang thu tiền: tên, mã, phân loại, số lượng, đơn giá, thành tiền -->
            <div v-if="hd.gio.length" class="bh-qr-sp" data-testid="bh-qr-san-pham">
              <p class="bh-qr-sp-tieu-de">Sản phẩm ({{ tongSoLuong(hd.gio) }})</p>
              <ul>
                <li v-for="d in hd.gio" :key="d.id">
                  <span class="bh-qr-sp-ten">
                    <b>{{ d.ten }}</b>
                    <small class="text-muted d-block">{{ d.ma }}<template v-if="d.phanLoai"> · {{ d.phanLoai }}</template></small>
                  </span>
                  <span class="bh-qr-sp-tien">
                    {{ d.soLuong }} × {{ formatMoney(d.donGia) }} <s v-if="dangGiamTheoDot(d)" class="text-muted small fw-normal">{{ formatMoney(d.giaGoc) }}</s>
                    <b class="d-block">{{ formatMoney(d.donGia * d.soLuong) }}</b>
                  </span>
                </li>
              </ul>
            </div>
            <template v-if="ckGiaLap">
              <div v-if="ckGiaLap.daNhan" class="bh-ck-da-nhan"><i class="bi bi-check-circle-fill" aria-hidden="true"></i> Đã nhận tiền<template v-if="ckGiaLap.maGiaoDich"> · {{ ckGiaLap.maGiaoDich }}</template></div>
              <div v-else class="bh-ck-cho"><span class="spinner-border spinner-border-sm" aria-hidden="true"></span> Đang chờ khách chuyển khoản</div>
            </template>
            <template v-else>
              <label class="ad-label mt-2" for="bh-ma-gd">Mã giao dịch</label>
              <input id="bh-ma-gd" v-model="hd.p.maGiaoDich" type="text" class="form-control ad-control" maxlength="100" placeholder="Mã giao dịch ngân hàng (nếu có)" />
            </template>
          </div>
          <div v-else-if="hd.p.phuongThuc !== 'TIEN_MAT' && tt.chuyenKhoan > 0" class="bh-qr">
            <div class="small text-muted">Chưa cấu hình tài khoản nhận tiền nên không hiện mã QR (xem frontend/src/constants/thanhToan.js).</div>
            <label class="ad-label mt-2" for="bh-ma-gd">Mã giao dịch</label>
            <input id="bh-ma-gd" v-model="hd.p.maGiaoDich" type="text" class="form-control ad-control" maxlength="100" placeholder="Mã giao dịch ngân hàng (nếu có)" />
          </div>
          <BaseModal v-if="moQrTo && (ckGiaLap ? qrGiaLap : qrUrl)" title="Quét mã để chuyển khoản" size="md" @close="moQrTo = false">
            <div class="bh-qr-to" data-testid="bh-qr-to">
              <img :src="ckGiaLap ? qrGiaLap : qrUrl" :alt="`Mã QR chuyển khoản ${formatMoney(thongTinCk.soTien)}`" width="340" height="340" />
              <dl class="bh-qr-tt">
                <div v-if="thongTinCk.nganHang"><dt>Ngân hàng</dt><dd>{{ thongTinCk.nganHang }}</dd></div>
                <div v-if="thongTinCk.soTaiKhoan"><dt>Số tài khoản</dt><dd class="bh-qr-stk">{{ thongTinCk.soTaiKhoan }}</dd></div>
                <div v-if="thongTinCk.chuTaiKhoan"><dt>Chủ tài khoản</dt><dd>{{ thongTinCk.chuTaiKhoan }}</dd></div>
                <div><dt>Số tiền</dt><dd class="bh-qr-tien">{{ formatMoney(thongTinCk.soTien) }}</dd></div>
                <div><dt>Nội dung</dt><dd class="fw-bold">{{ thongTinCk.noiDung }}</dd></div>
              </dl>
              <div v-if="hd.gio.length" class="bh-qr-sp">
                <p class="bh-qr-sp-tieu-de">Sản phẩm ({{ tongSoLuong(hd.gio) }})</p>
                <ul>
                  <li v-for="d in hd.gio" :key="d.id">
                    <span class="bh-qr-sp-ten">
                      <b>{{ d.ten }}</b>
                      <small class="text-muted d-block">{{ d.ma }}<template v-if="d.phanLoai"> · {{ d.phanLoai }}</template></small>
                    </span>
                    <span class="bh-qr-sp-tien">
                      {{ d.soLuong }} × {{ formatMoney(d.donGia) }} <s v-if="dangGiamTheoDot(d)" class="text-muted small fw-normal">{{ formatMoney(d.giaGoc) }}</s>
                      <b class="d-block">{{ formatMoney(d.donGia * d.soLuong) }}</b>
                    </span>
                  </li>
                </ul>
              </div>
            </div>
          </BaseModal>

          <dl class="bh-tong mt-2">
            <div v-if="tt.conThieu > 0 && hd.p.tienMat" class="text-danger fw-semibold"><dt>Còn thiếu</dt><dd>{{ formatMoney(tt.conThieu) }}</dd></div>
            <div v-if="tt.tienThua > 0" class="bh-thua"><dt>Tiền thừa trả khách</dt><dd>{{ formatMoney(tt.tienThua) }}</dd></div>
          </dl>
          <label class="ad-label" for="bh-ghi-chu">Ghi chú</label>
          <input id="bh-ghi-chu" v-model="hd.p.ghiChu" type="text" class="form-control ad-control" maxlength="500" placeholder="Ghi chú cho hóa đơn (không bắt buộc)" />

          <!-- Hủy hóa đơn chờ bằng dấu X trên tab hóa đơn -->
          <div class="bh-nut-hang">
            <button type="button" class="ad-btn ad-btn-primary bh-nut-tt" :disabled="dangGui" :title="lyDoKhongThanhToan || 'Thanh toán (F9)'" @click="moXacNhan">
              <i class="bi bi-check2-circle" aria-hidden="true"></i> Thanh toán {{ formatMoney(tt.phaiTra) }}
            </button>
          </div>
          <p v-if="goiYThanhToan && hd.gio.length" class="ad-hint text-center mb-0 mt-1">{{ goiYThanhToan }}</p>
        </section>
      </aside>
    </div>

    <!-- Hộp thoại xác nhận thanh toán chuẩn nghiệp vụ POS -->
    <BaseModal v-if="hoiPhieu" title="Phiếu giảm giá vừa thay đổi" size="md" @close="hoiPhieu = null">
      <div data-testid="bh-hoi-phieu">
        <p v-for="(d, i) in hoiPhieu.dong" :key="i" class="bh-hoi-phieu-dong"><i class="bi bi-ticket-perforated" aria-hidden="true"></i> {{ d }}</p>
        <div class="d-flex flex-wrap justify-content-end gap-2 mt-2">
          <button v-for="n in hoiPhieu.nut" :key="n.nhan" type="button" class="ad-btn" :class="{ 'ad-btn-primary': n.chinh }" @click="chonTrongHoiPhieu(n)">{{ n.nhan }}</button>
        </div>
      </div>
    </BaseModal>
    <BaseModal v-if="xacNhan" title="Xác nhận thanh toán" size="md" @close="xacNhan = false">
      <div class="bh-xn-modal">
        <!-- Khối hiển thị số tiền thanh toán chính nổi bật -->
        <div class="bh-xn-tong">
          <div class="bh-xn-tong-nhan">TỔNG TIỀN THANH TOÁN</div>
          <div class="bh-xn-tong-so">{{ formatMoney(tt.phaiTra) }}</div>
        </div>

        <!-- Đủ thông tin trước khi chốt: đơn và người nhận, từng sản phẩm, các dòng tiền, cách trả -->
        <div class="bh-xn-thong-tin" data-testid="bh-xn-don">
          <div class="bh-xn-dong">
            <span class="bh-xn-nhan"><i class="bi bi-receipt me-1 text-primary"></i>Hóa đơn:</span>
            <span class="bh-xn-gia-tri fw-semibold">{{ hd.ten }} ({{ tongSoLuong(hd.gio) }} sản phẩm)</span>
          </div>
          <div v-if="auth.trangThai.nguoiDung?.hoTen" class="bh-xn-dong">
            <span class="bh-xn-nhan"><i class="bi bi-person-badge me-1 text-primary"></i>Nhân viên:</span>
            <span class="bh-xn-gia-tri">{{ auth.trangThai.nguoiDung.hoTen }}</span>
          </div>
          <div class="bh-xn-dong">
            <span class="bh-xn-nhan"><i class="bi bi-person me-1 text-primary"></i>Khách hàng:</span>
            <span class="bh-xn-gia-tri">{{ hd.khach?.hoTen ? `${hd.khach.hoTen} (${hd.khach.sdt || '—'})` : 'Khách lẻ (Khách vãng lai)' }}</span>
          </div>
          <div v-if="hd.p.giaoHang" class="bh-xn-dong">
            <span class="bh-xn-nhan"><i class="bi bi-truck me-1 text-primary"></i>Giao tới:</span>
            <span class="bh-xn-gia-tri">{{ hd.p.nguoiNhan.hoTen }} · {{ hd.p.nguoiNhan.sdt }}<br />{{ diaChiGiao }}</span>
          </div>
          <div v-if="hd.p.ghiChu?.trim()" class="bh-xn-dong">
            <span class="bh-xn-nhan"><i class="bi bi-pencil me-1 text-primary"></i>Ghi chú:</span>
            <span class="bh-xn-gia-tri">{{ hd.p.ghiChu.trim() }}</span>
          </div>
        </div>

        <div class="bh-xn-thong-tin bh-xn-sp" data-testid="bh-xn-san-pham">
          <p class="bh-qr-sp-tieu-de">Sản phẩm ({{ tongSoLuong(hd.gio) }})</p>
          <ul>
            <li v-for="d in hd.gio" :key="d.id">
              <span class="bh-qr-sp-ten">
                <b>{{ d.ten }}</b>
                <small class="text-muted d-block">{{ d.ma }}<template v-if="d.phanLoai"> · {{ d.phanLoai }}</template></small>
              </span>
              <span class="bh-qr-sp-tien">
                {{ d.soLuong }} × {{ formatMoney(d.donGia) }}
                <s v-if="dangGiamTheoDot(d)" class="text-muted small ms-1">{{ formatMoney(d.giaGoc) }}</s>
                <b class="d-block">{{ formatMoney(d.donGia * d.soLuong) }}</b>
              </span>
            </li>
          </ul>
        </div>

        <div class="bh-xn-thong-tin" data-testid="bh-xn-tien">
          <template v-for="d in tienDon.dong" :key="d.khoa">
            <div v-if="d.khoa !== 'tong-thanh-toan'" class="bh-xn-dong">
              <span class="bh-xn-nhan">{{ d.nhan }}<template v-if="d.khoa === 'tong-tien-hang'"> ({{ tongSoLuong(hd.gio) }} sản phẩm)</template><template v-if="d.ma"> ({{ d.ma }})</template>:</span>
              <span class="bh-xn-gia-tri fw-semibold">{{ chuDongTien(d) }}</span>
            </div>
          </template>
        </div>

        <div class="bh-xn-thong-tin" data-testid="bh-xn-thanh-toan">
          <div class="bh-xn-dong">
            <span class="bh-xn-nhan"><i class="bi bi-credit-card me-1 text-primary"></i>Phương thức:</span>
            <span class="bh-xn-gia-tri fw-medium">
              <span class="ad-pill" :class="hd.p.phuongThuc === 'CHUYEN_KHOAN' ? 'ad-pill-blue' : hd.p.phuongThuc === 'KET_HOP' ? 'ad-pill-purple' : 'ad-pill-green'">
                {{ hd.p.phuongThuc === 'CHUYEN_KHOAN' ? 'Chuyển khoản' : hd.p.phuongThuc === 'KET_HOP' ? 'Kết hợp' : 'Tiền mặt' }}
              </span>
            </span>
          </div>
          <div v-if="tt.chuyenKhoan > 0" class="bh-xn-dong">
            <span class="bh-xn-nhan">Tiền chuyển khoản:</span>
            <span class="bh-xn-gia-tri fw-semibold text-primary">{{ formatMoney(tt.chuyenKhoan) }}</span>
          </div>
          <div v-if="hd.p.phuongThuc !== 'TIEN_MAT' && hd.p.maGiaoDich?.trim()" class="bh-xn-dong">
            <span class="bh-xn-nhan">Mã giao dịch:</span>
            <span class="bh-xn-gia-tri">{{ hd.p.maGiaoDich.trim() }}</span>
          </div>
          <div v-if="tt.tienMat > 0 && hd.p.phuongThuc !== 'CHUYEN_KHOAN'" class="bh-xn-dong">
            <span class="bh-xn-nhan">Tiền khách đưa:</span>
            <span class="bh-xn-gia-tri fw-semibold text-dark">{{ formatMoney(tt.tienMat) }}</span>
          </div>
          <div v-if="tt.tienThua > 0" class="bh-xn-dong bh-xn-dong-thua">
            <span class="bh-xn-nhan text-success fw-semibold"><i class="bi bi-cash-stack me-1"></i>Tiền thừa trả khách:</span>
            <span class="bh-xn-gia-tri text-success fw-bold fs-6">{{ formatMoney(tt.tienThua) }}</span>
          </div>
        </div>
      </div>

      <template #footer>
        <button type="button" class="ad-btn" :disabled="dangGui" @click="xacNhan = false">
          Hủy
        </button>
        <button
          type="button"
          class="ad-btn ad-btn-primary px-4 fw-medium"
          :disabled="dangGui"
          @click="thanhToan"
        ><span v-if="dangGui" class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>Thanh toán</button>
      </template>
    </BaseModal>
    <ConfirmDialog
      v-if="dongSapBo"
      title="Bỏ sản phẩm khỏi hóa đơn"
      :message="`Bỏ ${dongSapBo.ten}${dongSapBo.phanLoai ? ` (${dongSapBo.phanLoai})` : ''}, số lượng ${dongSapBo.soLuong}, khỏi ${hd.ten}? Sản phẩm sẽ được trả lại kho.`"
      confirm-text="Bỏ"
      variant="danger"
      @confirm="xoaDong(dongSapBo)"
      @cancel="dongSapBo = null"
    />
    <ConfirmDialog
      v-if="xoaHd"
      title="Xóa hóa đơn chờ"
      :message="`${xoaHd.maHoaDon} đang có ${xoaHd.soLuong} sản phẩm. Hủy hóa đơn chờ này? Sản phẩm sẽ được trả lại kho.`"
      confirm-text="Xóa"
      variant="danger"
      @confirm="xoaHoaDon(xoaHd)"
      @cancel="xoaHd = null"
    />
    <GiaoCaModal v-if="moCa" @close="moCa = false" />

    <!-- Chọn sản phẩm: hộp thoại có lọc + bảng + phân trang -->
    <BaseModal v-if="moChonSp" title="Chọn sản phẩm" size="xl" @close="moChonSp = false">
      <TimSanPham ref="timSp" trong-hop :khoa-them="canVaoCa" :gia-theo-gio="giaTheoGio" @chon="themSanPham" />
      <template #footer>
        <span class="me-auto small text-muted">Đang thêm vào <b>{{ hd.maHoaDon || 'hóa đơn mới' }}</b> · {{ tongSoLuong(hd.gio) }} sản phẩm trong giỏ</span>
        <button type="button" class="ad-btn" data-testid="bh-dong-chon-sp" @click="moChonSp = false">Đóng</button>
      </template>
    </BaseModal>
    <!-- Popup sản phẩm đã đổi giá: OK thì thêm dòng mới theo giá mới, dòng cũ giữ giá cũ -->
    <BaseModal v-if="hoiGia" title="Sản phẩm đã đổi giá" size="md" @close="hoiGia = null">
      <div data-testid="bh-hoi-gia">
        <p class="mb-2"><b>{{ hoiGia.ten }}</b> <span class="ad-code">{{ hoiGia.ma }}</span></p>
        <p class="mb-2">
          Giá đã đổi từ <b>{{ formatMoney(hoiGia.donGiaCu) }}</b> thành <b class="text-danger">{{ formatMoney(hoiGia.donGiaMoi) }}</b>.
        </p>
        <p class="mb-0 text-muted small">
          Dòng đang có trong hóa đơn giữ giá cũ. Bấm OK để thêm {{ hoiGia.soLuong }} sản phẩm thành dòng mới theo giá mới.
        </p>
      </div>
      <template #footer>
        <button type="button" class="ad-btn" data-testid="bh-hoi-gia-huy" @click="hoiGia = null">Hủy</button>
        <button type="button" class="ad-btn ad-btn-primary" data-testid="bh-hoi-gia-ok" :disabled="dangLam" @click="dongYGiaMoi">OK</button>
      </template>
    </BaseModal>
    <QuetMaModal v-if="moCamera" @close="moCamera = false" @ma="onMaCamera" />
    <KhachHangAddressModal
      v-if="modalDiaChiKhach.open && hd.khach"
      :customer="hd.khach"
      chon
      :mo-them-moi="modalDiaChiKhach.moThemMoi"
      @select="apDungDiaChiGiao"
      @close="modalDiaChiKhach.open = false"
    />
  </div>
</template>


<style scoped>
.bh-gia-doi {
  color: #c2410c;
  font-weight: 600;
}
.bh-gia-doi-banner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.6rem;
  margin-bottom: 0.75rem;
  padding: 0.55rem 0.85rem;
  border-radius: 10px;
  background: #fff7ed;
  border: 1px solid #fed7aa;
  color: #9a3412;
  font-size: 0.84rem;
}
.bh-gia-doi-banner span {
  flex: 1;
  min-width: 200px;
}
.bh-khoi-giao .bh-tieu-de-hang {
  margin-bottom: 0.75rem;
}
.bh-giao-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}
.bh-btn-dc {
  height: 32px;
  font-size: 0.8rem;
  font-weight: 600;
  padding: 0 0.75rem;
  border-radius: 9px;
  border: 1px solid var(--fs-line, #e2e8f0);
  background: #fff;
  color: #334155;
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.05);
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  line-height: 1;
  transition: all 0.15s ease;
}
.bh-btn-dc:hover:not(:disabled) {
  background: var(--fs-hover-bg, #f8fafc);
  border-color: var(--fs-primary-line, #93c5fd);
  color: var(--fs-primary-dark, #075fc0);
}
.bh-chua-ca {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  background: #fff4e5;
  color: #92400e;
  border-radius: 12px;
  padding: 0.75rem 1rem;
  margin-bottom: 1rem;
}
.bh-qua-gio {
  border: 1px solid #fdba74;
  background: #fff7ed;
  color: #9a3412;
}
.bh-chua-ca span {
  flex: 1;
}
.bh-tabs {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.4rem;
}
/* Khối hóa đơn chờ (trên giỏ hàng) */
.bh-khoi-cho {
  padding: 0.85rem 1rem;
}
.bh-cho-dau {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
  margin-bottom: 0.65rem;
}
.bh-cho-dau .bh-phim {
  margin-left: auto;
}
/* Đầu giỏ hàng: ô quét mã + camera + Chọn sản phẩm */
.bh-gio-dau {
  flex-wrap: wrap;
  gap: 0.75rem;
}
.bh-gio-dau .ad-card-head {
  gap: 0.6rem;
}
.bh-gio-cong-cu {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}
.bh-o-ma {
  width: 250px;
}
/* Bảng giỏ hàng: cột ảnh / thao tác hẹp và căn giữa, số lượng + tồn kho xếp trên dưới */
.bh-gio th,
.bh-gio td {
  vertical-align: middle;
}
.bh-cot-anh {
  width: 72px;
}
.bh-cot-thao-tac {
  width: 90px;
}
.bh-cot-ten {
  min-width: 180px;
}
.bh-thanh-tien {
  color: var(--fs-primary-dark, #075fc0);
}
.bh-cot-sl {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 0.25rem;
}
/* Tiêu đề Thông tin đơn hàng + công tắc Giao hàng */
.bh-tieu-de-hang {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 0.75rem;
}
.bh-cong-tac {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
  font-size: 0.85rem;
  font-weight: 600;
  color: #475569;
  cursor: pointer;
}
/* Công tắc gạt (ô checkbox thật ẩn đi, vẫn bấm / Tab / Space được) */
.bh-cong-tac {
  position: relative;
}
.bh-cong-tac-o {
  position: absolute;
  opacity: 0;
  width: 1px;
  height: 1px;
}
.bh-cong-tac-ray {
  position: relative;
  flex: none;
  width: 40px;
  height: 22px;
  border-radius: 999px;
  background: #cbd5e1;
  transition: background-color 0.2s ease;
}
.bh-cong-tac-nut {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.3);
  transition: transform 0.2s ease;
}
.bh-cong-tac-o:checked + .bh-cong-tac-ray {
  background: var(--fs-primary, #0977ec);
}
.bh-cong-tac-o:checked + .bh-cong-tac-ray .bh-cong-tac-nut {
  transform: translateX(18px);
}
.bh-cong-tac-o:focus-visible + .bh-cong-tac-ray {
  outline: 3px solid rgba(9, 119, 236, 0.35);
  outline-offset: 2px;
}
@media (prefers-reduced-motion: reduce) {
  .bh-cong-tac-ray,
  .bh-cong-tac-nut {
    transition: none;
  }
}
/* ----- Dòng phiếu giảm giá: nhãn bên trái, ô chọn bên phải ----- */
.bh-dong-phieu {
  display: flex;
  align-items: center;
  gap: 0.75rem;
}
.bh-nhan-dong {
  flex: none;
  font-size: 0.86rem;
  color: var(--fs-muted, #64748b);
}
/* Phiếu đang áp dụng: cùng kiểu với dòng gợi ý "Mua thêm" (cô: hai dòng trình bày giống nhau) */
.bh-hoi-phieu-dong {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
  padding: 10px 12px;
  font-size: 0.9rem;
  color: #1e3a8a;
  background: #eff6ff;
  border-radius: 10px;
}
.bh-phieu-ap {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  padding: 0.5rem 0.65rem;
  border-radius: 8px;
  background: #ecfdf5;
  color: #1e293b;
  font-size: 0.85rem;
  line-height: 1.45;
}
.bh-phieu-ap > .bi {
  flex: none;
  color: #16a34a;
  font-size: 1rem;
  line-height: 1.3;
}
/* Cụm "(giảm 159.000 ₫)" không bị ngắt giữa chừng */
.bh-lien {
  white-space: nowrap;
}
.bh-phieu-ap.is-trong {
  background: #f8fafc;
  color: var(--fs-muted, #64748b);
}
.bh-phieu-ap.is-trong > .bi {
  color: var(--fs-muted, #64748b);
}
.bh-phieu-ap-chu {
  flex: 1;
  min-width: 0;
}
.bh-phieu-ap-chu b {
  color: #15803d;
}
/* Nút nhỏ gắn ở mép trên bên phải khung phiếu (góp ý 22/11): không chiếm chỗ của dòng chữ */
.bh-phieu-ap.co-nut-doi {
  margin-top: 0.6rem;
}
.bh-phieu-doi {
  position: absolute;
  top: 0;
  right: 0.5rem;
  transform: translateY(-50%);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  padding: 0;
  font-size: 0.72rem;
  color: #fff;
  background: #2563eb;
  border: 2px solid #fff;
  border-radius: 50%;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.25);
}
.bh-phieu-doi:hover:not(:disabled) {
  background: #1d4ed8;
}
.bh-phieu-doi:disabled {
  opacity: 0.5;
}
.bh-phieu-tot {
  display: inline-block;
  margin-left: 0.25rem;
  padding: 0 0.4rem;
  border-radius: 999px;
  background: #16a34a;
  color: #fff;
  font-size: 0.7rem;
  font-weight: 700;
  vertical-align: 1px;
}
/* Ghi chú mua thêm để được phiếu mới: nền xanh nhạt, chữ đậm cho dễ đọc */
.bh-goi-y-ngan b {
  color: var(--fs-primary-dark, #075fc0);
}
.bh-phieu-thong-tin {
  display: block;
  margin-top: 4px;
  padding-top: 4px;
  border-top: 1px dashed #bbf7d0;
  font-size: 0.78rem;
  font-weight: 400;
  color: #475569;
}
.bh-goi-y-ngan .bi-lightbulb {
  color: #f59e0b;
}
.bh-goi-y-ngan {
  margin: 0.4rem 0 0;
  padding: 0.4rem 0.6rem;
  border-radius: 8px;
  background: #eff6ff;
  color: #1e293b;
  font-size: 0.82rem;
}
.bh-nut-hang {
  display: grid;
  margin-top: 1rem;
}
.bh-nut-hang .ad-btn {
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  padding-inline: 0.6rem;
}
.bh-nut-hang .bh-nut-tt {
  margin-top: 0;
  font-size: 0.98rem;
}
.bh-tab {
  display: flex;
  align-items: center;
  border: 1px solid var(--fs-line, #e6eaf0);
  border-radius: 10px;
  background: #fff;
  overflow: hidden;
}
.bh-tab.active {
  border-color: var(--fs-primary, #0977ec);
  background: var(--fs-primary-soft, #e7f1fd);
}
.bh-tab-ten {
  border: 0;
  background: transparent;
  padding: 0.45rem 0.4rem 0.45rem 0.75rem;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 0.4rem;
}
.bh-tab.active .bh-tab-ten {
  color: var(--fs-primary-dark, #075fc0);
}
.bh-tab-so {
  min-width: 1.3rem;
  border-radius: 999px;
  background: var(--fs-primary, #0977ec);
  color: #fff;
  font-size: 0.72rem;
  padding: 0 0.35rem;
}
/* Nút x hủy hóa đơn chờ: màu xanh thương hiệu (giống logo) */
.bh-tab-xoa {
  border: 0;
  background: transparent;
  padding: 0.45rem 0.55rem;
  color: var(--fs-primary, #0977ec);
}
.bh-tab-xoa:hover {
  color: var(--fs-primary-dark, #075fc0);
  background: var(--fs-primary-soft, #e7f1fd);
}
.bh-tab-them {
  border: 1px dashed #c9d3df;
  background: transparent;
  border-radius: 10px;
  padding: 0.45rem 0.75rem;
  font-weight: 600;
  color: var(--fs-text-2, #4b5563);
}
.bh-tab-them:disabled {
  opacity: 0.5;
}
.bh-phim {
  margin-left: auto;
  font-size: 0.8rem;
  color: var(--fs-muted, #7b8794);
}
.bh-luoi {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(360px, 420px);
  gap: 1rem;
  align-items: start;
}
.bh-trai {
  display: grid;
  gap: 1rem;
  min-width: 0;
}
.bh-phai {
  display: grid;
  gap: 1rem;
  position: sticky;
  top: 1rem;
  /* Không để chữ dài (tên phiếu, số tiền) đẩy cột rộng ra ngoài màn hình */
  min-width: 0;
}
.bh-phai > .ad-card {
  min-width: 0;
  max-width: 100%;
}
.bh-khoi {
  padding: 1rem;
}
.bh-tieu-de {
  font-size: 0.98rem;
  font-weight: 700;
  margin: 0 0 0.75rem;
  display: flex;
  gap: 0.45rem;
  align-items: center;
}
.bh-dong-sp {
  display: flex;
  gap: 0.6rem;
  align-items: center;
}
.bh-dong-anh {
  position: relative;
  width: 46px;
  height: 46px;
  margin: 0 auto;
  border-radius: 8px;
  background: var(--fs-surface, #f7f9fc);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  color: #c3ccd7;
  flex-shrink: 0;
}
.bh-dong-anh img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}
.bh-giam-anh {
  position: absolute;
  top: 0;
  left: 0;
  padding: 1px 4px;
  border-bottom-right-radius: 7px;
  background: #dc2626;
  color: #fff;
  font-size: 0.62rem;
  font-weight: 700;
  line-height: 1.4;
}
.bh-sl {
  display: inline-flex;
  align-items: center;
  border: 1px solid var(--fs-line, #e6eaf0);
  border-radius: 9px;
  overflow: hidden;
}
.bh-sl button {
  border: 0;
  background: var(--fs-surface, #f7f9fc);
  width: 30px;
  height: 32px;
}
.bh-sl button:disabled {
  opacity: 0.4;
}
.bh-sl input {
  width: 52px;
  border: 0;
  text-align: center;
  height: 32px;
  -moz-appearance: textfield;
}
.bh-sl input::-webkit-outer-spin-button,
.bh-sl input::-webkit-inner-spin-button {
  -webkit-appearance: none;
  margin: 0;
}

.bh-phieu {
  display: flex;
  gap: 0.6rem;
  align-items: flex-start;
  border: 1px solid var(--fs-line, #e6eaf0);
  border-radius: 10px;
  padding: 0.5rem 0.65rem;
  cursor: pointer;
}
.bh-phieu.active {
  border-color: var(--fs-primary, #0977ec);
  background: var(--fs-primary-soft, #e7f1fd);
}
.bh-phieu.is-khong {
  opacity: 0.7;
  cursor: not-allowed;
}
.bh-tong {
  margin: 0 0 0.75rem;
  display: grid;
  gap: 0.35rem;
}
.bh-tong > div {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
}
.bh-tong dt {
  font-weight: 500;
}
.bh-tong dd {
  margin: 0;
  font-weight: 600;
  white-space: nowrap;
}
.bh-phai-tra {
  border-top: 1px dashed var(--fs-line, #e6eaf0);
  padding-top: 0.45rem;
  font-size: 1.15rem;
  color: var(--fs-primary-dark, #075fc0);
}
.bh-thua {
  color: #15803d;
  font-weight: 700;
  font-size: 1.05rem;
}
/* Các dòng tiền của đơn: kẻ mảnh giữa các dòng, nhãn nhạt, số đậm */
.bh-tong-don {
  margin: 0.75rem 0;
  gap: 0;
}
.bh-tong-don > div {
  align-items: center;
  min-height: 2.6rem;
  border-bottom: 1px solid var(--fs-line, #eef1f5);
}
.bh-tong-don dt {
  font-weight: 400;
  color: var(--fs-muted, #64748b);
  font-size: 0.88rem;
  display: flex;
  align-items: center;
  gap: 0.5rem;
}
.bh-tong-don .bh-tien-giam-dot {
  color: #16a34a;
}
.bh-tong-don .bh-phi-ship-mo {
  font-weight: 500;
  color: var(--fs-muted, #64748b);
}
.bh-dong-phu {
  min-height: 2rem;
  font-size: 0.82rem;
}
.bh-tong-don .bh-dong-phu dd {
  font-weight: 500;
  color: var(--fs-muted, #64748b);
}
.bh-ghn :deep(.vc-ten) {
  display: none;
}
.bh-ghn :deep(.vc-logo) {
  height: 18px;
}
.bh-tien-giam,
.bh-mien-phi-ship {
  color: #16a34a;
}
.bh-tong-don .bh-phai-tra {
  border-top: 0;
  border-bottom: 0;
  padding-top: 0.25rem;
  font-size: 1.05rem;
  color: inherit;
}
.bh-tong-don .bh-phai-tra dt {
  font-weight: 700;
  color: var(--fs-text, #0f172a);
  font-size: 1rem;
}
.bh-tong-don .bh-phai-tra dd {
  font-weight: 800;
}
.bh-nhan-muc {
  display: block;
  margin-bottom: 0.35rem;
  font-size: 0.86rem;
  font-weight: 600;
}
.bh-pt {
  margin: 0;
  padding: 0;
  border: 0;
}
.bh-pt .form-check-label {
  font-size: 0.88rem;
}
.bh-qr {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 0.35rem;
  margin-top: 0.75rem;
  padding: 0.85rem;
  border: 1px solid var(--fs-line-soft, #e8edf3);
  border-radius: 12px;
  background: var(--fs-surface, #f7f9fc);
}
.bh-qr-anh {
  position: relative;
  align-self: center;
  padding: 6px;
  border: 1px solid var(--fs-line, #dbe3ee);
  border-radius: 12px;
  background: #fff;
  cursor: zoom-in;
}
.bh-qr-anh img {
  display: block;
  width: 210px;
  height: 210px;
}
.bh-qr-phong {
  position: absolute;
  right: 8px;
  bottom: 8px;
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.7);
  color: #fff;
  font-size: 0.7rem;
  opacity: 0;
  transition: opacity 0.15s ease;
}
.bh-qr-anh:hover .bh-qr-phong,
.bh-qr-anh:focus-visible .bh-qr-phong {
  opacity: 1;
}
.bh-qr-tieu-de {
  margin: 0.25rem 0 0;
  text-align: center;
  font-weight: 700;
  font-size: 0.92rem;
}
.bh-qr-tt {
  margin: 0;
  font-size: 0.86rem;
}
.bh-qr-tt > div {
  display: flex;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.3rem 0;
  border-bottom: 1px dashed var(--fs-line, #dbe3ee);
}
.bh-qr-tt > div:last-child {
  border-bottom: 0;
}
.bh-qr-sp {
  margin-top: 0.4rem;
  padding-top: 0.5rem;
  border-top: 1px solid var(--fs-line, #dbe3ee);
  font-size: 0.84rem;
}
.bh-qr-sp-tieu-de {
  margin: 0 0 0.3rem;
  font-weight: 700;
}
.bh-qr-sp ul,
.bh-xn-sp ul {
  margin: 0;
  padding: 0;
  list-style: none;
}
.bh-qr-sp li,
.bh-xn-sp li {
  display: flex;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.3rem 0;
  border-bottom: 1px dashed var(--fs-line, #dbe3ee);
}
.bh-qr-sp li:last-child,
.bh-xn-sp li:last-child {
  border-bottom: 0;
}
.bh-xn-sp {
  padding-top: 0.6rem;
  padding-bottom: 0.5rem;
  font-size: 0.86rem;
}
.bh-qr-sp-ten {
  min-width: 0;
  word-break: break-word;
}
.bh-qr-sp-tien {
  flex-shrink: 0;
  text-align: right;
  white-space: nowrap;
}
.bh-qr-tt dt {
  font-weight: 400;
  color: var(--fs-muted, #64748b);
}
.bh-qr-tt dd {
  margin: 0;
  text-align: right;
  word-break: break-word;
}
.bh-qr-stk {
  font-weight: 700;
  letter-spacing: 0.04em;
}
.bh-qr-tien {
  font-weight: 800;
  color: var(--fs-primary, #0977ec);
}
.bh-qr-to {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1rem;
}
.bh-qr-to img {
  width: min(340px, 100%);
  height: auto;
  padding: 8px;
  border: 1px solid var(--fs-line, #dbe3ee);
  border-radius: 14px;
  background: #fff;
}
.bh-qr-to .bh-qr-tt {
  width: 100%;
  max-width: 360px;
  font-size: 0.95rem;
}
.bh-ck-cho,
.bh-ck-da-nhan {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  margin: 0.4rem 0 0.25rem;
  font-size: 0.85rem;
  font-weight: 600;
}
.bh-ck-cho {
  color: #b45309;
}
.bh-ck-da-nhan {
  color: #15803d;
}
.bh-nut-tt {
  width: 100%;
  justify-content: center;
  padding: 0.8rem;
  font-size: 1.05rem;
  margin-top: 1rem;
}
/* Modal xác nhận thanh toán */
.bh-xn-modal {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}
.bh-xn-tong {
  text-align: center;
  padding: 1rem;
  background: #f0f7ff;
  border: 1px solid #cbe2fe;
  border-radius: 12px;
}
.bh-xn-tong-nhan {
  font-size: 0.78rem;
  font-weight: 700;
  letter-spacing: 0.05em;
  color: var(--fs-primary-dark, #075fc0);
  margin-bottom: 0.25rem;
}
.bh-xn-tong-so {
  font-size: 1.85rem;
  font-weight: 800;
  color: var(--fs-primary, #0977ec);
  line-height: 1.1;
}
.bh-xn-thong-tin {
  background: var(--fs-surface, #f8fafc);
  border: 1px solid var(--fs-line, #e6eaf0);
  border-radius: 12px;
  padding: 0.4rem 0.9rem;
}
.bh-xn-dong {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
  padding: 0.5rem 0;
  border-bottom: 1px solid var(--fs-line-soft, #edf1f6);
  font-size: 0.92rem;
}
.bh-xn-dong:last-child {
  border-bottom: 0;
}
.bh-xn-nhan {
  color: #64748b;
}
.bh-xn-gia-tri {
  color: #1e293b;
  text-align: right;
}
.bh-xn-dong-thua {
  background: #f0fdf4;
  margin: 0.2rem -0.9rem -0.4rem;
  padding: 0.6rem 0.9rem;
  border-radius: 0 0 11px 11px;
  border-top: 1px solid #bbf7d0;
}
@media (max-width: 1200px) {
  .bh-luoi {
    grid-template-columns: 1fr;
  }
  .bh-phai {
    position: static;
  }
}
</style>
