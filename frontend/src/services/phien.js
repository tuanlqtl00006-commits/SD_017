// Phiên đăng nhập lưu trên trình duyệt: { token, hetHan, nguoiDung, nho }.
// Tách RIÊNG 2 khu vực để đăng nhập quản trị và khách hàng online song song trên cùng trình duyệt không ghi đè nhau:
//  - admin (QUAN_LY / NHAN_VIEN / THU_NGAN) -> khóa 'fs_phien'
//  - khach (KHACH_HANG trên /shop, /ho-tro) -> khóa 'fs_phien_khach'
// "Ghi nhớ đăng nhập" -> localStorage (đóng trình duyệt mở lại vẫn còn); không ghi nhớ -> sessionStorage (đóng tab là mất).
// Khi đọc, ưu tiên sessionStorage của chính tab hiện tại trước localStorage để nhân đôi tab (Duplicate) không bị phiên cũ ở localStorage đè lên.
// Tách riêng khỏi useAuth để api.js đọc token mà không bị vòng import (api.js <- useAuth <- api.js).
export const KHU_VUC_ADMIN = 'admin'
export const KHU_VUC_KHACH = 'khach'

const KHOA_THEO_KHU_VUC = {
  [KHU_VUC_ADMIN]: 'fs_phien',
  [KHU_VUC_KHACH]: 'fs_phien_khach',
}

/** Xác định đường dẫn thuộc khu vực bán hàng online (khách) hay trang quản trị. */
export function khuVucTuDuongDan(duongDan) {
  const p = String(duongDan || '').split(/[?#]/)[0]
  if (p === '/shop' || p.startsWith('/shop/') || p === '/ho-tro' || p === '/gio-hang' || p === '/thanh-toan') {
    return KHU_VUC_KHACH
  }
  return KHU_VUC_ADMIN
}

function chuanHoaKhuVuc(khuVuc) {
  return khuVuc === KHU_VUC_KHACH ? KHU_VUC_KHACH : KHU_VUC_ADMIN
}

function khuVucMacDinh() {
  if (typeof window !== 'undefined' && window.location?.pathname) {
    return khuVucTuDuongDan(window.location.pathname)
  }
  return KHU_VUC_ADMIN
}

let khuVucHienTai = khuVucMacDinh()

const boNho = {
  [KHU_VUC_ADMIN]: undefined, // undefined = chưa đọc; null = chưa đăng nhập
  [KHU_VUC_KHACH]: undefined,
}

export function layKhuVucHienTai() {
  return khuVucHienTai
}

export function datKhuVucHienTai(khuVuc) {
  khuVucHienTai = chuanHoaKhuVuc(khuVuc)
  return khuVucHienTai
}

function khuVucPhien(khuVuc) {
  return khuVuc === KHU_VUC_ADMIN || khuVuc === KHU_VUC_KHACH ? khuVuc : khuVucHienTai
}

function khoHopLeChoKhuVuc(phien, khuVuc) {
  const vaiTro = phien?.nguoiDung?.vaiTro
  if (khuVuc === KHU_VUC_ADMIN) return vaiTro !== 'KHACH_HANG'
  return !vaiTro || vaiTro === 'KHACH_HANG'
}

function docKho(khuVuc) {
  const khoa = KHOA_THEO_KHU_VUC[khuVuc]
  for (const ten of ['sessionStorage', 'localStorage']) {
    try {
      const s = window[ten]?.getItem(khoa)
      if (!s) continue
      const parsed = JSON.parse(s)
      // Di chuyển tự động phiên KHACH_HANG cũ còn sót trong 'fs_phien' sang 'fs_phien_khach' (trước đây dùng chung 1 khóa)
      if (khuVuc === KHU_VUC_ADMIN && parsed?.nguoiDung?.vaiTro === 'KHACH_HANG') {
        try {
          if (!window[ten].getItem(KHOA_THEO_KHU_VUC[KHU_VUC_KHACH])) {
            window[ten].setItem(KHOA_THEO_KHU_VUC[KHU_VUC_KHACH], s)
            boNho[KHU_VUC_KHACH] = undefined
          }
          window[ten].removeItem(khoa)
        } catch {
          // bỏ qua nếu trình duyệt chặn ghi
        }
        continue
      }
      if (!khoHopLeChoKhuVuc(parsed, khuVuc)) {
        try {
          window[ten].removeItem(khoa)
        } catch {
          // bỏ qua
        }
        continue
      }
      return parsed
    } catch {
      // trình duyệt chặn bộ nhớ (chế độ riêng tư...) hoặc dữ liệu hỏng: coi như chưa đăng nhập
    }
  }
  return null
}

function conHan(p) {
  if (!p?.token) return false
  if (!p.hetHan) return true
  const t = Date.parse(p.hetHan)
  return Number.isNaN(t) || t > Date.now()
}

/** Phiên hiện tại của khu vực (mặc định theo khu vực đang mở; đã hết hạn thì coi như không có). */
export function layPhien(khuVuc) {
  const kv = khuVucPhien(khuVuc)
  if (boNho[kv] === undefined) boNho[kv] = docKho(kv)
  if (boNho[kv] && !conHan(boNho[kv])) {
    xoaPhien(kv)
    return null
  }
  return boNho[kv]
}

export function luuPhien(phien, khuVuc) {
  const kv =
    khuVuc === KHU_VUC_ADMIN || khuVuc === KHU_VUC_KHACH
      ? khuVuc
      : phien?.nguoiDung?.vaiTro === 'KHACH_HANG'
        ? KHU_VUC_KHACH
        : KHU_VUC_ADMIN
  const khoa = KHOA_THEO_KHU_VUC[kv]
  boNho[kv] = phien
  try {
    window.localStorage.removeItem(khoa)
    window.sessionStorage.removeItem(khoa)
    const kho = phien.nho === false ? window.sessionStorage : window.localStorage
    kho.setItem(khoa, JSON.stringify(phien))
  } catch {
    // không lưu được thì phiên chỉ sống tới khi tải lại trang
  }
}

/** Xóa phiên của một khu vực; không truyền khuVuc thì xóa cả hai (tiện cho test / dọn sạch). */
export function xoaPhien(khuVuc) {
  const ds = khuVuc === KHU_VUC_ADMIN || khuVuc === KHU_VUC_KHACH ? [khuVuc] : [KHU_VUC_ADMIN, KHU_VUC_KHACH]
  for (const kv of ds) {
    const khoa = KHOA_THEO_KHU_VUC[kv]
    boNho[kv] = null
    try {
      window.localStorage.removeItem(khoa)
      window.sessionStorage.removeItem(khoa)
    } catch {
      // bỏ qua
    }
  }
}

/** Chỉ dùng trong test: xóa cache RAM của phien.js để đọc lại từ localStorage / sessionStorage như tab mới. */
export function _datLaiBoNhoPhien() {
  boNho[KHU_VUC_ADMIN] = undefined
  boNho[KHU_VUC_KHACH] = undefined
}

export function layToken(khuVuc) {
  return layPhien(khuVuc)?.token || null
}

// Khi API báo hết phiên (401): MainLayout / main.js đăng ký hàm đưa người dùng về trang đăng nhập.
let xuLyHetPhien = null
export function datXuLyHetPhien(fn) {
  xuLyHetPhien = fn
}
export function baoHetPhien(lyDo, khuVuc) {
  if (xuLyHetPhien) xuLyHetPhien(lyDo, khuVucPhien(khuVuc))
}

/** Chỉ cho quay lại đường dẫn trong trang (chặn chuyển hướng ra trang ngoài qua ?quayLai=//web-la.com). */
export function duongDanQuayLaiAnToan(p) {
  if (typeof p !== 'string' || !p.startsWith('/') || p.startsWith('//') || p.startsWith('/\\')) return null
  if (p.startsWith('/dang-nhap')) return null
  return p
}

// Khi API báo nhân viên chưa vào ca (409 CHUA_NHAN_CA, vd ca vừa bị kết ở cửa sổ khác): main.js đưa về trang Vào ca.
let xuLyChuaVaoCa = null
export function datXuLyChuaVaoCa(fn) {
  xuLyChuaVaoCa = fn
}
export function baoChuaVaoCa() {
  if (xuLyChuaVaoCa) xuLyChuaVaoCa()
}

// Case khó "chuyển quyền nhân viên": mỗi phản hồi API của nhân viên có header X-Vai-Tro (vai trò đọc lại từ CSDL).
// Khác vai trò đang lưu (quản lý vừa đổi quyền trong lúc người này đang làm việc) thì main.js cập nhật menu / chuyển trang.
let xuLyDoiVaiTro = null
export function datXuLyDoiVaiTro(fn) {
  xuLyDoiVaiTro = fn
}
export function baoVaiTro(vaiTro) {
  if (khuVucHienTai !== KHU_VUC_ADMIN) return
  const cu = layPhien(KHU_VUC_ADMIN)?.nguoiDung?.vaiTro
  if (!vaiTro || !cu || cu === 'KHACH_HANG' || cu === vaiTro) return
  if (xuLyDoiVaiTro) xuLyDoiVaiTro(vaiTro, cu)
}
