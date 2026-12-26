import { reactive, readonly } from 'vue'
import api from '../services/api'
import { layPhien } from '../services/phien'

/*
 * Sản phẩm khách tự lưu khi xem web: yêu thích, đã xem gần đây, đang chọn để so sánh.
 * Lưu trên trình duyệt, TÁCH RIÊNG theo tài khoản như giỏ hàng. Khách chưa đăng nhập lưu ở khóa "khach", đăng nhập rồi thì gộp vào tài khoản.
 * Riêng YÊU THÍCH của khách đã đăng nhập còn lưu trên máy chủ (/api/khach/yeu-thich) nên máy nào cũng thấy; bản trên trình duyệt chỉ để hiện
 * ngay và dùng khi mất mạng. choGop: các món bấm yêu thích mà máy chủ chưa nhận, lần sau gửi lại.
 */
export const SO_SANH_TOI_DA = 3
export const DA_XEM_TOI_DA = 12
export const YEU_THICH_TOI_DA = 100
const TIEN_TO = 'footstyle_luu'

// lucLuu: { id: { gia, het } } giá thấp nhất và hết / còn hàng của sản phẩm LÚC bấm yêu thích, để sau này báo giảm giá hay có hàng lại
const trangThai = reactive({ yeuThich: [], daXem: [], soSanh: [], lucLuu: {}, choGop: [] })
// Tài khoản: danh sách đã lấy từ máy chủ chưa, có nhận email khi giảm giá / có hàng lại không
const taiKhoan = reactive({ daDongBo: false, baoMail: false, coEmail: false })
let khoaDangDung = null
let lanDoi = 0

const khoa = () => {
  const nd = layPhien('khach')?.nguoiDung
  return nd?.id ? `${TIEN_TO}_kh${nd.id}` : `${TIEN_TO}_khach`
}

const soId = (ds) => [...new Set((Array.isArray(ds) ? ds : []).map(Number).filter((n) => Number.isInteger(n) && n > 0))]

/** Chỉ giữ mốc của sản phẩm còn trong danh sách yêu thích và có giá hợp lệ. */
function soMoc(moc, ids) {
  const kq = {}
  for (const id of ids) {
    const m = moc?.[id]
    if (Number(m?.gia) > 0) kq[id] = { gia: Number(m.gia), het: m.het === true }
  }
  return kq
}

function doc(k) {
  let d = null
  try {
    d = JSON.parse(localStorage.getItem(k) || 'null')
  } catch {
    // dữ liệu hỏng: coi như chưa lưu gì
  }
  return {
    yeuThich: soId(d?.yeuThich),
    // Bản lưu trước khi có đồng bộ (không có choGop): mọi món đều chưa có trên máy chủ
    choGop: Array.isArray(d?.choGop) ? soId(d.choGop) : soId(d?.yeuThich),
    lucLuu: soMoc(d?.lucLuu, soId(d?.yeuThich)),
    daXem: soId(d?.daXem),
    soSanh: (Array.isArray(d?.soSanh) ? d.soSanh : []).filter((x) => Number(x?.id) > 0).map((x) => ({ id: Number(x.id), ten: String(x.ten || ''), anh: String(x.anh || '') })),
  }
}

function ghi() {
  try {
    localStorage.setItem(khoaDangDung, JSON.stringify(trangThai))
  } catch {
    // trình duyệt chặn bộ nhớ: vẫn dùng được trong lần mở này
  }
}

const laTaiKhoan = () => !!layPhien('khach')?.nguoiDung?.id
const monGui = (id) => ({ id, gia: trangThai.lucLuu[id]?.gia ?? null, het: trangThai.lucLuu[id]?.het === true })

function nhanTuMayChu(d) {
  if (!Array.isArray(d?.ds)) return
  trangThai.yeuThich = soId(d.ds.map((m) => m.id)).slice(0, YEU_THICH_TOI_DA)
  trangThai.lucLuu = soMoc(Object.fromEntries(d.ds.map((m) => [m.id, m])), trangThai.yeuThich)
  trangThai.choGop = []
  Object.assign(taiKhoan, { daDongBo: true, baoMail: d.baoMail === true, coEmail: d.coEmail === true })
  ghi()
}

/** Gửi các món máy chủ chưa có rồi lấy danh sách của tài khoản. Mất mạng thì giữ bản trên trình duyệt. */
export async function dongBoYeuThich() {
  if (!laTaiKhoan()) return
  const k = khoaDangDung
  const lan = lanDoi
  const gui = trangThai.choGop.filter((id) => trangThai.yeuThich.includes(id))
  try {
    const { data } = gui.length ? await api.post('/khach/yeu-thich/gop', gui.map(monGui)) : await api.get('/khach/yeu-thich')
    if (k !== khoaDangDung) return // đã đổi tài khoản
    if (lan !== lanDoi) return dongBoYeuThich() // khách vừa bấm thêm / bỏ trong lúc chờ
    nhanTuMayChu(data)
  } catch {
    // chưa nối được máy chủ: lần mở sau đồng bộ lại
  }
}

async function guiThayDoi(id, them) {
  if (!laTaiKhoan()) return
  const k = khoaDangDung
  const lan = ++lanDoi
  if (them) trangThai.choGop = soId([...trangThai.choGop, id])
  try {
    const { data } = await (them ? api.put(`/khach/yeu-thich/${id}`, monGui(id)) : api.delete(`/khach/yeu-thich/${id}`))
    // Còn thao tác mới hơn, hoặc còn món chưa gửi được: đừng ghi đè bằng danh sách này
    if (k === khoaDangDung && lan === lanDoi && trangThai.choGop.every((x) => x === id)) nhanTuMayChu(data)
    else if (k === khoaDangDung) trangThai.choGop = trangThai.choGop.filter((x) => x !== id)
    ghi()
  } catch {
    // món thêm còn trong choGop nên lần sau gửi lại
  }
}

/** Bật / tắt email khi món yêu thích giảm giá hoặc có hàng lại; lỗi thì ném ra cho màn báo. */
export async function datBaoMail(bat) {
  const { data } = await api.put('/khach/yeu-thich/bao-mail', { bat })
  Object.assign(taiKhoan, { baoMail: data.baoMail === true, coEmail: data.coEmail === true })
}

/** Đọc lại theo tài khoản hiện tại (gọi khi đăng nhập / đăng xuất); có dữ liệu lúc chưa đăng nhập thì gộp vào. */
export function napSanPhamLuu() {
  khoaDangDung = khoa()
  lanDoi++
  Object.assign(taiKhoan, { daDongBo: false, baoMail: false, coEmail: false })
  docTheoKhoa()
  dongBoYeuThich()
}

function docTheoKhoa() {
  const d = doc(khoaDangDung)
  const khoaKhach = `${TIEN_TO}_khach`
  if (khoaDangDung !== khoaKhach && localStorage.getItem(khoaKhach)) {
    const k = doc(khoaKhach)
    d.yeuThich = soId([...k.yeuThich, ...d.yeuThich]).slice(0, YEU_THICH_TOI_DA)
    d.lucLuu = soMoc({ ...k.lucLuu, ...d.lucLuu }, d.yeuThich) // trùng thì giữ mốc của tài khoản
    d.choGop = soId([...k.yeuThich, ...d.choGop])
    d.daXem = soId([...k.daXem, ...d.daXem]).slice(0, DA_XEM_TOI_DA)
    if (k.soSanh.length) d.soSanh = k.soSanh
    Object.assign(trangThai, d)
    ghi()
    localStorage.removeItem(khoaKhach)
    return
  }
  Object.assign(trangThai, d)
}

export function useSanPhamLuu() {
  if (khoaDangDung !== khoa()) napSanPhamLuu()

  const laYeuThich = (id) => trangThai.yeuThich.includes(Number(id))
  /** Trả về true nếu sau khi bấm sản phẩm đang được yêu thích. sp: sản phẩm có minPrice, tongSoLuongTon thì nhớ giá lúc lưu. */
  function doiYeuThich(id, sp) {
    const n = Number(id)
    if (laYeuThich(n)) trangThai.yeuThich = trangThai.yeuThich.filter((x) => x !== n)
    else trangThai.yeuThich = [n, ...trangThai.yeuThich].slice(0, YEU_THICH_TOI_DA)
    const moc = { ...trangThai.lucLuu, [n]: laYeuThich(n) ? { gia: sp?.minPrice, het: sp?.tongSoLuongTon === 0 } : undefined }
    trangThai.lucLuu = soMoc(moc, trangThai.yeuThich)
    trangThai.choGop = trangThai.choGop.filter((x) => trangThai.yeuThich.includes(x))
    guiThayDoi(n, laYeuThich(n))
    ghi()
    return laYeuThich(n)
  }

  /** So sản phẩm (giá, tồn mới nhất) với lúc lưu: { giam, tang, coLai, het }; không có mốc thì mọi thứ là 0 / false. */
  function doiSoVoiLucLuu(sp) {
    const m = trangThai.lucLuu[sp?.id]
    const gia = Number(sp?.minPrice) || 0
    const lech = m && gia > 0 ? m.gia - gia : 0
    const ton = typeof sp?.tongSoLuongTon === 'number' ? sp.tongSoLuongTon : null
    return { giam: Math.max(0, lech), tang: Math.max(0, -lech), coLai: m?.het === true && ton > 0, het: ton === 0 }
  }

  function ghiDaXem(id) {
    const n = Number(id)
    if (!n) return
    trangThai.daXem = [n, ...trangThai.daXem.filter((x) => x !== n)].slice(0, DA_XEM_TOI_DA)
    ghi()
  }

  const dangSoSanh = (id) => trangThai.soSanh.some((x) => x.id === Number(id))
  /** 'them' | 'bo' | 'day' (đã đủ số sản phẩm tối đa). */
  function doiSoSanh(sp) {
    const id = Number(sp?.id)
    if (dangSoSanh(id)) {
      trangThai.soSanh = trangThai.soSanh.filter((x) => x.id !== id)
      ghi()
      return 'bo'
    }
    if (trangThai.soSanh.length >= SO_SANH_TOI_DA) return 'day'
    trangThai.soSanh = [...trangThai.soSanh, { id, ten: sp.ten || '', anh: sp.anhChinh || '' }]
    ghi()
    return 'them'
  }
  function xoaSoSanh() {
    trangThai.soSanh = []
    ghi()
  }

  return { luu: readonly(trangThai), taiKhoan: readonly(taiKhoan), laYeuThich, doiYeuThich, doiSoVoiLucLuu, ghiDaXem, dangSoSanh, doiSoSanh, xoaSoSanh }
}
