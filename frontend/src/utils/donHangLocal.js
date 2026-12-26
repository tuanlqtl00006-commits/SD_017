import { layPhien } from '../services/phien'

// Đơn hàng khách đặt online được lưu tạm trên trình duyệt, TÁCH RIÊNG THEO TỪNG TÀI KHOẢN
// (đăng xuất / đổi tài khoản thì không thấy đơn của người khác). Khách chưa đăng nhập dùng khóa "khach".
const TIEN_TO = 'footstyle_orders'

export function khoaDonHang() {
  const nd = layPhien('khach')?.nguoiDung
  return nd?.id ? `${TIEN_TO}_kh${nd.id}` : `${TIEN_TO}_khach`
}

export function docDonHang() {
  try {
    const raw = localStorage.getItem(khoaDonHang())
    return raw ? JSON.parse(raw) : []
  } catch {
    return []
  }
}

export function ghiDonHang(ds) {
  try {
    localStorage.setItem(khoaDonHang(), JSON.stringify(ds))
  } catch {
    // trình duyệt chặn bộ nhớ: bỏ qua
  }
}

/** Mọi đơn lưu trên máy (mọi tài khoản) - chỉ dùng cho tra cứu theo mã đơn. */
export function docTatCaDonHang() {
  const kq = []
  try {
    for (let i = 0; i < localStorage.length; i++) {
      const k = localStorage.key(i)
      if (k && k.startsWith(TIEN_TO)) {
        const ds = JSON.parse(localStorage.getItem(k) || '[]')
        if (Array.isArray(ds)) kq.push(...ds)
      }
    }
  } catch {
    // bỏ qua dữ liệu hỏng
  }
  return kq
}

// Trạng thái của backend (0 hủy, 1 chờ xác nhận, 2 đã xác nhận, 3 chờ lấy hàng, 4 đang giao, 5 đã giao, 6 hoàn thành, 8 giao thất bại)
// -> trạng thái dùng ở trang Tài khoản (0 chờ xác nhận, 1 đã xác nhận, 2 đang giao, 3 hoàn thành, 6 đã hủy, 7 hoàn tiền)
const TRANG_THAI_TU_BACKEND = {
  0: [6, 'Đã hủy'],
  1: [0, 'Chờ xác nhận'],
  2: [1, 'Đã xác nhận'],
  3: [1, 'Chờ lấy hàng'],
  4: [2, 'Đang giao hàng'],
  5: [2, 'Đã giao hàng'],
  6: [3, 'Hoàn thành'],
  7: [7, 'Hoàn tiền'],
  8: [2, 'Giao hàng thất bại'],
}

// Món hàng của máy chủ -> dạng dùng ở trang Tài khoản
const monTuMayChu = (c) => ({
  sanPhamId: c.idSanPham,
  sanPhamTen: c.tenSanPham || 'Sản phẩm',
  maSpct: c.maSpct || '',
  mauSac: c.mauSac || '',
  trongLuong: c.trongLuong || '',
  chuVi: c.chuVi || '',
  soLuong: c.soLuong,
  giaBan: Number(c.donGia) || 0,
})

/**
 * Danh sách đơn thật của khách từ máy chủ (GET /khach/don-hang) -> dạng dùng ở trang Tài khoản, rồi lưu lại trên máy.
 * Đơn chỉ còn trong trình duyệt mà máy chủ không có (đã xóa khỏi CSDL) thì bỏ. Giữ các thông tin khác đã lưu lúc đặt (vd tên phương thức).
 */
export function nhanDonTuMayChu(dsMayChu) {
  const cu = new Map(docDonHang().map((o) => [o.maHoaDon, o]))
  const ds = dsMayChu.map((d) => {
    const m = TRANG_THAI_TU_BACKEND[Number(d.trangThai)] || [0, 'Chờ xác nhận']
    return {
      ...cu.get(d.maHoaDon),
      maHoaDon: d.maHoaDon,
      ngayTao: d.ngayTao,
      taiQuay: !!d.taiQuay,
      trangThai: m[0],
      trangThaiText: m[1],
      tongThanhToan: Number(d.thanhTien) || 0,
      idPhuongThucThanhToan: d.idPhuongThucThanhToan,
      daThanhToanDu: d.daThanhToanDu ?? true,
      items: (d.chiTiet || []).map(monTuMayChu),
    }
  })
  ghiDonHang(ds)
  return ds
}

/**
 * Đơn lưu trên máy chỉ là bản sao lúc đặt; trạng thái thật do cửa hàng cập nhật ở backend.
 * Hỏi backend (đường dẫn công khai tra cứu) rồi cập nhật trạng thái từng đơn, lưu lại. Trả về danh sách mới.
 * `hoiBackend(maHoaDon)` trả về dữ liệu tra cứu của backend (hoặc ném lỗi nếu không có đơn / mất kết nối thì giữ nguyên).
 */
export async function dongBoTrangThaiDon(ds, hoiBackend) {
  let doi = false
  await Promise.all(
    ds.map(async (o) => {
      try {
        const d = await hoiBackend(o.maHoaDon)
        const m = TRANG_THAI_TU_BACKEND[Number(d?.trangThai)]
        if (m && (o.trangThai !== m[0] || o.trangThaiText !== m[1])) {
          o.trangThai = m[0]
          o.trangThaiText = m[1]
          doi = true
        }
        if (d?.idPhuongThucThanhToan != null && o.idPhuongThucThanhToan !== d.idPhuongThucThanhToan) {
          o.idPhuongThucThanhToan = d.idPhuongThucThanhToan
          doi = true
        }
        if (d?.daThanhToanDu != null && o.daThanhToanDu !== d.daThanhToanDu) {
          o.daThanhToanDu = d.daThanhToanDu
          doi = true
        }
        // Món hàng lấy theo hóa đơn thật (bản lưu lúc đặt có thể thiếu tên sản phẩm / sai biến thể)
        const chiTiet = Array.isArray(d?.chiTiet) ? d.chiTiet : []
        if (chiTiet.length) {
          const items = chiTiet.map(monTuMayChu)
          if (JSON.stringify(items) !== JSON.stringify(o.items)) {
            o.items = items
            doi = true
          }
        }
      } catch {
        // không có đơn trên backend (đơn cũ chỉ lưu trên máy) hoặc mất kết nối: giữ trạng thái đang lưu
      }
    }),
  )
  if (doi) ghiDonHang(ds)
  return ds
}
