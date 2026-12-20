import { computed, reactive } from 'vue'
import api from '../services/api'
import {
  datKhuVucHienTai,
  KHU_VUC_ADMIN,
  KHU_VUC_KHACH,
  layKhuVucHienTai,
  layPhien,
  luuPhien,
  xoaPhien,
} from '../services/phien'
import { datLaiGiaoCa } from './useGiaoCa'
import { useCartStore } from '../stores/cart'

// Trạng thái đăng nhập dùng chung toàn trang (một bản duy nhất, giống useToast).
// Tách riêng 2 khu vực 'admin' (fs_phien) và 'khach' (fs_phien_khach) để mở song song trang quản trị và trang online
// trên cùng trình duyệt không bao giờ ghi đè nhau.
//  - nguoiDung: { id, ma, hoTen, email, vaiTro: 'QUAN_LY' | 'NHAN_VIEN' | 'THU_NGAN' | 'KHACH_HANG', tenVaiTro } hoặc null
//  - batDangNhap: backend có bật đăng nhập không (app.auth.bat); false thì khu vực quản trị dùng luôn quyền quản lý, không cần đăng nhập
/** Nạp lại giỏ hàng của tài khoản hiện tại (mỗi tài khoản một giỏ riêng). Chưa có pinia (vd. môi trường kiểm thử) thì bỏ qua. */
function napLaiGioHang(lamRong = false) {
  try {
    const gio = useCartStore()
    if (lamRong) gio.clearCart()
    else gio.taiLai()
  } catch {
    // chưa khởi tạo pinia
  }
}

const khuVucDau = layKhuVucHienTai()

const trangThai = reactive({
  khuVuc: khuVucDau,
  nguoiDung: layPhien(khuVucDau)?.nguoiDung ?? null,
  batDangNhap: null,
  daKhoiTao: false,
})
const daKhoiTaoTheoKhuVuc = {
  [KHU_VUC_ADMIN]: false,
  [KHU_VUC_KHACH]: false,
}
const dangKhoiTaoTheoKhuVuc = {
  [KHU_VUC_ADMIN]: null,
  [KHU_VUC_KHACH]: null,
}

const daDangNhap = computed(() => !!trangThai.nguoiDung)
const laQuanLy = computed(() => trangThai.nguoiDung?.vaiTro === 'QUAN_LY')
const laKhachHang = computed(() => trangThai.nguoiDung?.vaiTro === 'KHACH_HANG')
const laThuNgan = computed(() => trangThai.nguoiDung?.vaiTro === 'THU_NGAN' || /thu ngân/i.test(trangThai.nguoiDung?.tenVaiTro || ''))
const laNhanVienBanHang = computed(() => !laQuanLy.value && !laKhachHang.value && !laThuNgan.value)
// Vai trò theo cách gọi của menu / router: 'quan-ly' | 'nhan-vien' | 'thu-ngan' | 'khach-hang'
// (khách hàng đăng nhập ở trang bán online không được vào trang quản trị)
const vaiTro = computed(() => (laQuanLy.value ? 'quan-ly' : laKhachHang.value ? 'khach-hang' : laThuNgan.value ? 'thu-ngan' : 'nhan-vien'))

/** Chuyển ngữ cảnh phiên giữa trang quản trị ('admin') và trang online ('khach'). */
function chonKhuVuc(khuVucMoi) {
  const kv = datKhuVucHienTai(khuVucMoi)
  const doi = kv !== trangThai.khuVuc
  trangThai.khuVuc = kv
  if (doi) {
    trangThai.nguoiDung = layPhien(kv)?.nguoiDung ?? null
    trangThai.daKhoiTao = daKhoiTaoTheoKhuVuc[kv]
    if (kv === KHU_VUC_KHACH) napLaiGioHang()
  }
  return kv
}

/** Hỏi backend có bật đăng nhập không + xác nhận lại phiên đang lưu của khu vực tương ứng. */
async function khoiTao(khuVuc) {
  const kv = khuVuc ? chonKhuVuc(khuVuc) : layKhuVucHienTai()
  if (daKhoiTaoTheoKhuVuc[kv] || (!khuVuc && trangThai.daKhoiTao && trangThai.khuVuc === kv)) {
    if (trangThai.khuVuc === kv) trangThai.daKhoiTao = true
    return
  }
  if (!dangKhoiTaoTheoKhuVuc[kv]) {
    dangKhoiTaoTheoKhuVuc[kv] = (async () => {
      try {
        const cauHinh = await api.get('/auth/cau-hinh')
        trangThai.batDangNhap = cauHinh.data?.batDangNhap !== false
        const phien = layPhien(kv)
        // Khi tắt đăng nhập (app.auth.bat=false), chỉ tự vào quyền quản lý ở khu vực admin; khu vực khách vẫn giữ trạng thái vãng lai nếu chưa đăng nhập khách
        const canXacNhan = kv === KHU_VUC_ADMIN ? !trangThai.batDangNhap || !!phien : !!phien
        if (canXacNhan) {
          const toi = await api.get('/auth/toi')
          const nd = toi.data
          const khopKhuVuc = kv === KHU_VUC_KHACH ? nd?.vaiTro === 'KHACH_HANG' : nd?.vaiTro !== 'KHACH_HANG'
          if (khopKhuVuc) {
            if (trangThai.khuVuc === kv) trangThai.nguoiDung = nd
            if (trangThai.batDangNhap && phien) luuPhien({ ...phien, nguoiDung: nd }, kv)
          } else {
            xoaPhien(kv)
            if (trangThai.khuVuc === kv) trangThai.nguoiDung = null
          }
        } else if (trangThai.khuVuc === kv) {
          trangThai.nguoiDung = null
        }
      } catch (e) {
        // 401: phiên cũ không còn dùng được. Mất kết nối: giữ phiên đang lưu để giao diện vẫn mở được (API sẽ tự báo lỗi).
        if (e?.status === 401) {
          xoaPhien(kv)
          if (trangThai.khuVuc === kv) trangThai.nguoiDung = null
        }
        if (trangThai.batDangNhap === null) trangThai.batDangNhap = true
      } finally {
        daKhoiTaoTheoKhuVuc[kv] = true
        if (trangThai.khuVuc === kv) trangThai.daKhoiTao = true
        dangKhoiTaoTheoKhuVuc[kv] = null
      }
    })()
  }
  await dangKhoiTaoTheoKhuVuc[kv]
}

/** Đăng nhập quản trị / nhân viên; lỗi (sai mật khẩu, bị khóa tạm...) ném lên cho form hiển thị. */
async function dangNhap({ taiKhoan, matKhau, nho = true }) {
  const res = await api.post('/auth/dang-nhap', { taiKhoan, matKhau })
  ghiPhien(res.data, nho, KHU_VUC_ADMIN)
  return res.data.nguoiDung
}

/** Đăng nhập khách hàng (bán hàng online). */
async function dangNhapKhachHang({ taiKhoan, matKhau, nho = true }) {
  const res = await api.post('/auth/khach-hang/dang-nhap', { taiKhoan, matKhau })
  ghiPhien(res.data, nho, KHU_VUC_KHACH)
  return res.data.nguoiDung
}

/** Lưu phiên mới (sau đăng nhập hoặc đổi mật khẩu - backend cấp token mới). */
function ghiPhien(kq, nho, khuVuc) {
  const kv =
    khuVuc === KHU_VUC_ADMIN || khuVuc === KHU_VUC_KHACH
      ? khuVuc
      : kq?.nguoiDung?.vaiTro === 'KHACH_HANG'
        ? KHU_VUC_KHACH
        : KHU_VUC_ADMIN
  const nhoHieuLuc = nho ?? layPhien(kv)?.nho ?? true
  const phienCu = layPhien(kv)
  if (kv === KHU_VUC_ADMIN && (phienCu?.nguoiDung?.id !== kq.nguoiDung?.id || phienCu?.nguoiDung?.vaiTro !== kq.nguoiDung?.vaiTro)) {
    datLaiGiaoCa() // đổi tài khoản quản trị/nhân viên: tải lại ca của người mới
  }
  datKhuVucHienTai(kv)
  luuPhien({ token: kq.token, hetHan: kq.hetHan, nguoiDung: kq.nguoiDung, nho: nhoHieuLuc }, kv)
  trangThai.khuVuc = kv
  trangThai.nguoiDung = kq.nguoiDung
  trangThai.batDangNhap = true
  daKhoiTaoTheoKhuVuc[kv] = true
  trangThai.daKhoiTao = true
  if (kv === KHU_VUC_KHACH) napLaiGioHang()
}

/** Quản lý vừa đổi vai trò của tài khoản đang đăng nhập (biết qua header X-Vai-Tro): giữ phiên, đổi vai trò, tải lại ca theo vai trò mới. */
function capNhatVaiTro(vaiTroMoi) {
  if (trangThai.khuVuc !== KHU_VUC_ADMIN) return
  if (!trangThai.nguoiDung || trangThai.nguoiDung.vaiTro === vaiTroMoi) return
  const tenVaiTro = vaiTroMoi === 'QUAN_LY' ? 'Quản lý' : vaiTroMoi === 'THU_NGAN' ? 'Thu ngân' : 'Nhân viên'
  const nguoiDung = { ...trangThai.nguoiDung, vaiTro: vaiTroMoi, tenVaiTro }
  const phien = layPhien(KHU_VUC_ADMIN)
  if (phien) luuPhien({ ...phien, nguoiDung }, KHU_VUC_ADMIN)
  trangThai.nguoiDung = nguoiDung
  datLaiGiaoCa()
}

/** Đăng xuất chỉ khu vực tương ứng (mặc định khu vực đang mở); không ảnh hưởng phiên của khu vực còn lại. */
function dangXuat(khuVuc) {
  const kv = khuVuc === KHU_VUC_ADMIN || khuVuc === KHU_VUC_KHACH ? khuVuc : trangThai.khuVuc
  const coPhien = !!layPhien(kv) || (trangThai.khuVuc === kv && !!trangThai.nguoiDung)
  xoaPhien(kv)
  if (trangThai.khuVuc === kv) trangThai.nguoiDung = null
  if (kv === KHU_VUC_ADMIN) datLaiGiaoCa()
  if (kv === KHU_VUC_KHACH && coPhien) napLaiGioHang(true) // đăng xuất khách: giỏ hàng trống (giỏ của tài khoản vẫn được giữ, đăng nhập lại sẽ thấy)
}

/** Trang mở đầu sau khi đăng nhập theo vai trò. */
function trangChu() {
  if (trangThai.nguoiDung?.vaiTro === 'KHACH_HANG') return '/shop'
  return laQuanLy.value ? '/thong-ke' : '/ban-hang'
}

/** Tên viết tắt cho ô avatar (Nguyễn Hoàng Long -> NL). */
const vietTat = computed(() => {
  const ten = (trangThai.nguoiDung?.hoTen || '').trim().split(/\s+/).filter(Boolean)
  if (!ten.length) return 'AD'
  return ((ten[0][0] || '') + (ten.length > 1 ? ten[ten.length - 1][0] : '')).toUpperCase()
})

export function useAuth() {
  return {
    trangThai,
    daDangNhap,
    laQuanLy,
    laKhachHang,
    laThuNgan,
    laNhanVienBanHang,
    vaiTro,
    vietTat,
    chonKhuVuc,
    khoiTao,
    dangNhap,
    dangNhapKhachHang,
    ghiPhien,
    capNhatVaiTro,
    dangXuat,
    trangChu,
  }
}

/** Chỉ dùng trong test: đưa về trạng thái ban đầu. */
export function _datLaiAuth(khuVuc = KHU_VUC_ADMIN) {
  const kv = datKhuVucHienTai(khuVuc)
  trangThai.khuVuc = kv
  trangThai.nguoiDung = layPhien(kv)?.nguoiDung ?? null
  trangThai.batDangNhap = null
  trangThai.daKhoiTao = false
  daKhoiTaoTheoKhuVuc[KHU_VUC_ADMIN] = false
  daKhoiTaoTheoKhuVuc[KHU_VUC_KHACH] = false
  dangKhoiTaoTheoKhuVuc[KHU_VUC_ADMIN] = null
  dangKhoiTaoTheoKhuVuc[KHU_VUC_KHACH] = null
}
