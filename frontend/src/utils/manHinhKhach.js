// Màn hình khách hàng ở quầy (góp ý 25/11): màn bán hàng gửi "ảnh chụp" hóa đơn đang chọn sang một cửa sổ riêng quay về phía khách.
// Hai cửa sổ cùng trình duyệt nên dùng BroadcastChannel (cập nhật ngay), kèm lưu bản mới nhất vào localStorage để cửa sổ vừa mở
// (hoặc F5) có ngay dữ liệu; trình duyệt không có BroadcastChannel thì nghe sự kiện "storage" của localStorage.
// Màn khách chỉ hiển thị, không gọi API.

export const KENH_MAN_KHACH = 'footstyle-man-hinh-khach'
export const KHOA_MAN_KHACH = 'footstyle_man_hinh_khach'
export const KHOA_LENH_MAN_KHACH = 'footstyle_lenh_man_khach'

const CHIEU_QUAY_TOI_KHACH = 'QUAY_TOI_KHACH'
const CHIEU_KHACH_TOI_QUAY = 'KHACH_TOI_QUAY'

function moKenh() {
  try {
    return typeof BroadcastChannel === 'function' ? new BroadcastChannel(KENH_MAN_KHACH) : null
  } catch {
    return null
  }
}

let kenhGui = null
let kenhLenh = null
let cuaSoManKhach = null

/** Mở (hoặc đưa lên trước nếu đang mở) cửa sổ màn hình khách hàng. Cần gọi trực tiếp trong sự kiện click để trình duyệt không chặn. */
export function moCuaSoManHinhKhach() {
  try {
    if (cuaSoManKhach && !cuaSoManKhach.closed) {
      cuaSoManKhach.focus()
      return cuaSoManKhach
    }
    cuaSoManKhach = window.open('/man-hinh-khach', KENH_MAN_KHACH, 'width=1200,height=800')
    return cuaSoManKhach
  } catch {
    return null
  }
}

/** Màn quầy gọi mỗi khi hóa đơn đang chọn đổi (thêm / xóa / đổi số lượng / đổi phiếu / chuyển hóa đơn chờ / hoàn tất thanh toán). */
export function guiManHinhKhach(banChup) {
  const goi = { ...banChup, __chieu: CHIEU_QUAY_TOI_KHACH, luc: Date.now() }
  try {
    localStorage.setItem(KHOA_MAN_KHACH, JSON.stringify(goi))
  } catch {
    // trình duyệt chặn lưu: vẫn gửi qua kênh
  }
  if (!kenhGui) kenhGui = moKenh()
  try {
    kenhGui?.postMessage(goi)
  } catch {
    // kênh đã đóng: lần sau mở lại
    kenhGui = null
  }
}

/** Bản mới nhất đã lưu (cửa sổ khách vừa mở). */
export function docManHinhKhach() {
  try {
    const s = localStorage.getItem(KHOA_MAN_KHACH)
    return s ? JSON.parse(s) : null
  } catch {
    return null
  }
}

/** Màn khách nghe thay đổi từ màn quầy; trả về hàm hủy nghe. */
export function ngheManHinhKhach(khiCo) {
  const kenh = moKenh()
  const quaKenh = (e) => {
    const d = e.data
    if (!d || d.__chieu === CHIEU_KHACH_TOI_QUAY) return
    khiCo(d)
  }
  const quaStorage = (e) => {
    if (e.key !== KHOA_MAN_KHACH || !e.newValue) return
    try {
      const d = JSON.parse(e.newValue)
      if (!d || d.__chieu === CHIEU_KHACH_TOI_QUAY) return
      khiCo(d)
    } catch {
      // dữ liệu hỏng: bỏ qua
    }
  }
  if (kenh) kenh.addEventListener('message', quaKenh)
  window.addEventListener('storage', quaStorage)
  return () => {
    if (kenh) {
      kenh.removeEventListener('message', quaKenh)
      kenh.close()
    }
    window.removeEventListener('storage', quaStorage)
  }
}

/** Màn khách gửi lệnh ngược lại cho màn quầy (vd: CHON_PHIEU, BO_PHIEU, YEU_CAU_DONG_BO). */
export function guiLenhTuManKhach(lenh) {
  const goi = { ...lenh, __chieu: CHIEU_KHACH_TOI_QUAY, luc: Date.now(), nonce: Math.random().toString(36).slice(2, 8) }
  try {
    localStorage.setItem(KHOA_LENH_MAN_KHACH, JSON.stringify(goi))
  } catch {
    // trình duyệt chặn lưu: vẫn gửi qua kênh
  }
  if (!kenhLenh) kenhLenh = moKenh()
  try {
    kenhLenh?.postMessage(goi)
  } catch {
    kenhLenh = null
  }
}

/** Màn quầy nghe lệnh từ màn khách; trả về hàm hủy nghe. */
export function ngheLenhTuManKhach(khiCo) {
  const kenh = moKenh()
  let nonceCuoi = ''
  const xuLy = (d) => {
    if (!d || d.__chieu !== CHIEU_KHACH_TOI_QUAY) return
    if (d.nonce && d.nonce === nonceCuoi) return
    nonceCuoi = d.nonce || ''
    khiCo(d)
  }
  const quaKenh = (e) => xuLy(e.data)
  const quaStorage = (e) => {
    if (e.key !== KHOA_LENH_MAN_KHACH || !e.newValue) return
    try {
      xuLy(JSON.parse(e.newValue))
    } catch {
      // dữ liệu hỏng: bỏ qua
    }
  }
  if (kenh) kenh.addEventListener('message', quaKenh)
  window.addEventListener('storage', quaStorage)
  return () => {
    if (kenh) {
      kenh.removeEventListener('message', quaKenh)
      kenh.close()
    }
    window.removeEventListener('storage', quaStorage)
  }
}
