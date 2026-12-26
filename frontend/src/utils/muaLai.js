import { cuaHangService } from '../services/cuaHangService'

/**
 * Mua lại một đơn cũ: thêm các món của đơn vào giỏ theo GIÁ VÀ TỒN KHO HIỆN TẠI (không lấy giá lúc mua).
 * items: [{ sanPhamId, sanPhamTen, maSpct, soLuong, giaBan }]; gioHang: store giỏ hàng.
 * Trả { daThem: số món (dòng) vào giỏ, thieu: [câu mô tả món hết hàng / không đủ / ngừng bán], doiGia: true nếu có món khác giá lúc mua }.
 */
export async function muaLaiDon(items, gioHang) {
  const kq = { daThem: 0, thieu: [], doiGia: false }
  // Đơn có thể tách một biến thể thành nhiều dòng khác giá: gộp lại, chỉ thêm một lần
  const mon = new Map()
  for (const it of items || []) {
    const ma = it.maSpct || it.bienTheMa || ''
    const m = mon.get(ma) || { ...it, ma, soLuong: 0 }
    m.soLuong += Number(it.soLuong) || 0
    mon.set(ma, m)
  }
  const idSp = [...new Set([...mon.values()].map((m) => m.sanPhamId).filter(Boolean))]
  const sp = new Map(await Promise.all(idSp.map(async (id) => [id, await cuaHangService.getChiTietSanPham(id).catch(() => null)])))
  for (const m of mon.values()) {
    const ten = m.sanPhamTen || 'Sản phẩm'
    const d = sp.get(m.sanPhamId)
    const v = m.ma && d?.variants.find((x) => x.maSpct === m.ma)
    if (!v) {
      kq.thieu.push(`${ten} (không còn bán)`)
      continue
    }
    if (!(v.soLuongTon > 0)) {
      kq.thieu.push(`${ten} (hết hàng)`)
      continue
    }
    const r = gioHang.addItem({
      sanPhamId: d.product.id,
      sanPhamTen: d.product.ten,
      sanPhamMa: d.product.ma,
      bienTheId: v.id,
      bienTheMa: v.maSpct,
      mauSac: v.tenMau,
      trongLuong: v.trongLuong,
      chuVi: v.chuVi,
      giaGoc: v.giaBan,
      giaBan: v.giaSauGiam,
      anh: d.product.anhChinh || '/logo.png',
      soLuong: m.soLuong,
      soLuongTon: v.soLuongTon,
    })
    if (r.status === 'maxed') {
      kq.thieu.push(`${ten} (giỏ đã có đủ ${r.maxStock} sản phẩm trong kho)`)
      continue
    }
    kq.daThem++
    if (r.actualAdded < m.soLuong) kq.thieu.push(`${ten} (chỉ thêm được ${r.actualAdded}/${m.soLuong})`)
    if (Number(m.giaBan) > 0 && Number(m.giaBan) !== Number(v.giaSauGiam)) kq.doiGia = true
  }
  return kq
}
