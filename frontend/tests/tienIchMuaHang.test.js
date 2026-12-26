import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

// Tiện ích mua hàng ở web khách (yêu thích, so sánh, mua lại đơn cũ, đơn lấy từ máy chủ) và trang Gợi ý nhập hàng của quản lý.
const { api, cuaHang } = vi.hoisted(() => ({
  api: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
  cuaHang: { getChiTietSanPham: vi.fn(), getDanhSachSanPham: vi.fn() },
}))
vi.mock('../src/services/api', () => ({ default: api }))
const { push } = vi.hoisted(() => ({ push: vi.fn() }))
vi.mock('vue-router', async (goc) => ({ ...(await goc()), useRouter: () => ({ push }) }))
vi.mock('../src/services/cuaHangService', () => ({ cuaHangService: cuaHang }))
vi.mock('../src/utils/exportExcel', () => ({ exportExcel: vi.fn() }))
let nguoi = null
vi.mock('../src/services/phien', async (goc) => ({ ...(await goc()), layPhien: () => (nguoi ? { nguoiDung: nguoi } : null) }))

import { napSanPhamLuu, useSanPhamLuu } from '../src/composables/useSanPhamLuu'
import { muaLaiDon } from '../src/utils/muaLai'
import { docDonHang, ghiDonHang, nhanDonTuMayChu } from '../src/utils/donHangLocal'
import { exportExcel } from '../src/utils/exportExcel'
import { useCartStore } from '../src/stores/cart'
import SoSanhView from '../src/views/client/SoSanhView.vue'
import YeuThichView from '../src/views/client/YeuThichView.vue'
import KhachLauChuaMuaPage from '../src/components/khachHang/KhachLauChuaMuaPage.vue'
import { docDsId } from '../src/utils/dsId'
import GoiYNhapHangPage from '../src/components/sanPham/GoiYNhapHangPage.vue'

const global = { stubs: { RouterLink: { props: ['to'], template: '<a><slot /></a>' } }, mocks: {} }
let w
beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  nguoi = null
  setActivePinia(createPinia())
  napSanPhamLuu()
})
afterEach(() => w?.unmount())

describe('Yêu thích / so sánh', () => {
  it('lưu riêng theo tài khoản; chọn lúc chưa đăng nhập thì gộp vào tài khoản khi đăng nhập', () => {
    let l = useSanPhamLuu()
    expect(l.doiYeuThich(1)).toBe(true)
    l.doiYeuThich(2)
    expect(l.doiYeuThich(1)).toBe(false)
    nguoi = { id: 7 }
    l = useSanPhamLuu()
    expect(l.luu.yeuThich).toEqual([2])
    l.doiYeuThich(5)
    nguoi = null
    napSanPhamLuu()
    expect(l.luu.yeuThich).toEqual([])
    nguoi = { id: 7 }
    napSanPhamLuu()
    expect(l.luu.yeuThich).toEqual([5, 2])
  })

  it('so sánh tối đa 3; đã xem không trùng, mới nhất lên đầu; dữ liệu hỏng thì coi như trống', () => {
    const l = useSanPhamLuu()
    for (const id of [1, 2, 3]) expect(l.doiSoSanh({ id, ten: `V${id}` })).toBe('them')
    expect(l.doiSoSanh({ id: 4 })).toBe('day')
    expect(l.doiSoSanh({ id: 2 })).toBe('bo')
    l.ghiDaXem(1)
    l.ghiDaXem(2)
    l.ghiDaXem(1)
    expect(l.luu.daXem).toEqual([1, 2])
    localStorage.setItem('footstyle_luu_khach', '{hong')
    napSanPhamLuu()
    expect(l.luu.soSanh).toEqual([])
    localStorage.setItem('footstyle_luu_khach', '{"yeuThich":"x","soSanh":[null,{"id":3}],"daXem":[0,-1,"9"]}')
    napSanPhamLuu()
    expect(l.luu.soSanh.map((x) => x.id)).toEqual([3])
    expect(l.luu.daXem).toEqual([9])
  })

  const sp = (id, them = {}) => ({ id, ten: `Vợt ${id}`, brandName: 'Yonex', xuatXu: 'Nhật Bản', chatLieu: 'Carbon', doCung: 'Cứng', diemCanBang: 'Nặng đầu', minPrice: 1_000_000, originalPrice: 1_000_000, tongSoLuongTon: 5, bienThe: [{ trongLuong: '4U', chuVi: 'G5', tenMau: 'Đỏ' }], ...them })

  it('trang so sánh: đánh dấu dòng khác nhau, lọc chỉ điểm khác; dưới 2 sản phẩm thì mời chọn thêm', async () => {
    cuaHang.getDanhSachSanPham.mockResolvedValue([sp(1), sp(2, { doCung: 'Dẻo' })])
    const l = useSanPhamLuu()
    l.doiSoSanh(sp(1))
    w = mount(SoSanhView, { global })
    await flushPromises()
    expect(w.find('[data-testid="ss-trong"]').text()).toContain('Chọn thêm')
    l.doiSoSanh(sp(2))
    await flushPromises()
    expect(w.findAll('tr.khac').map((r) => r.find('th').text())).toEqual(['Độ cứng thân'])
    await w.find('[data-testid="ss-chi-khac"]').setValue(true)
    expect(w.findAll('tbody tr')).toHaveLength(2)
  })

  it('trang yêu thích: sản phẩm ngừng bán thì báo và bỏ được, tải lỗi không báo nhầm', async () => {
    const l = useSanPhamLuu()
    l.doiYeuThich(1)
    l.doiYeuThich(99)
    cuaHang.getDanhSachSanPham.mockResolvedValue([sp(1)])
    w = mount(YeuThichView, { global: { ...global, stubs: { ...global.stubs, TheSanPham: { props: ['sp'], template: '<i class="the">{{ sp.ten }}</i>' } } } })
    await flushPromises()
    expect(w.findAll('.the')).toHaveLength(1)
    await w.find('[data-testid="yt-ngung-ban"] button').trigger('click')
    expect(l.luu.yeuThich).toEqual([1])
    w.unmount()
    cuaHang.getDanhSachSanPham.mockResolvedValue([])
    w = mount(YeuThichView, { global })
    await flushPromises()
    expect(w.find('[data-testid="yt-ngung-ban"]').exists()).toBe(false)
    expect(l.luu.yeuThich).toEqual([1])
  })
})

describe('Yêu thích nhớ giá lúc lưu', () => {
  const co = (id, minPrice, tongSoLuongTon) => ({ id, ten: `Vợt ${id}`, minPrice, tongSoLuongTon })

  it('báo rẻ hơn, có hàng lại, hết hàng; sản phẩm lưu kiểu cũ không có giá thì không báo gì', async () => {
    localStorage.setItem('footstyle_luu_khach', JSON.stringify({ yeuThich: [4] }))
    napSanPhamLuu()
    const l = useSanPhamLuu()
    l.doiYeuThich(1, co(1, 1_000_000, 5))
    l.doiYeuThich(2, co(2, 500_000, 0))
    l.doiYeuThich(3, co(3, 700_000, 2))
    cuaHang.getDanhSachSanPham.mockResolvedValue([co(1, 850_000, 5), co(2, 500_000, 3), co(3, 600_000, 0), co(4, 100_000, 1)])
    w = mount(YeuThichView, { global: { ...global, stubs: { ...global.stubs, TheSanPham: { props: ['sp', 'nhan'], template: '<i class="the">{{ sp.id }}:{{ nhan }}</i>' } } } })
    await flushPromises()
    expect(w.findAll('.the').map((x) => x.text())).toEqual(['3:Đang hết hàng', '2:Có hàng lại', '1:Giảm 150.000 ₫ so với lúc lưu', '4:'])
    expect(w.find('[data-testid="yt-tin-vui"]').text()).toBe('1 sản phẩm đang rẻ hơn lúc bạn lưu, 1 sản phẩm có hàng lại.')
  })

  it('bỏ yêu thích thì xóa mốc giá; đăng nhập gộp giữ mốc của tài khoản', () => {
    const l = useSanPhamLuu()
    l.doiYeuThich(1, co(1, 900_000, 5))
    l.doiYeuThich(2, co(2, 200_000, 5))
    nguoi = { id: 7 }
    localStorage.setItem('footstyle_luu_kh7', JSON.stringify({ yeuThich: [1], lucLuu: { 1: { gia: 1_000_000 }, 9: { gia: 5 } } }))
    napSanPhamLuu()
    expect(l.luu.lucLuu).toEqual({ 1: { gia: 1_000_000, het: false }, 2: { gia: 200_000, het: false } })
    l.doiYeuThich(1)
    expect(JSON.parse(localStorage.getItem('footstyle_luu_kh7')).lucLuu).toEqual({ 2: { gia: 200_000, het: false } })
  })
})

describe('Mua lại đơn cũ', () => {
  const bienThe = (id, ma, ton, gia = 900_000) => ({ id, maSpct: ma, tenMau: 'Đỏ', trongLuong: '4U', chuVi: 'G5', giaBan: 1_000_000, giaSauGiam: gia, soLuongTon: ton })
  const mon = (ma, soLuong, giaBan = 900_000, sanPhamId = 1) => ({ sanPhamId, sanPhamTen: `Vợt ${ma}`, maSpct: ma, soLuong, giaBan })

  it('theo giá và tồn hiện tại; gộp dòng cùng biến thể; báo món hết hàng, thiếu, ngừng bán', async () => {
    cuaHang.getChiTietSanPham.mockImplementation(async (id) => {
      if (id === 2) throw new Error('404')
      return { product: { id: 1, ten: 'Vợt', ma: 'SP1', anhChinh: '/a.png' }, variants: [bienThe(11, 'A', 10, 800_000), bienThe(12, 'B', 0), bienThe(13, 'C', 1)] }
    })
    const gio = useCartStore()
    const kq = await muaLaiDon([mon('A', 1), mon('A', 2, 950_000), mon('B', 1), mon('C', 3), mon('D', 1), mon('E', 1, 1, 2)], gio)
    expect(gio.items.map((i) => [i.bienTheMa, i.soLuong, i.giaBan])).toEqual([['A', 3, 800_000], ['C', 1, 900_000]])
    expect(kq.daThem).toBe(2)
    expect(kq.doiGia).toBe(true)
    expect(kq.thieu).toEqual(['Vợt B (hết hàng)', 'Vợt C (chỉ thêm được 1/3)', 'Vợt D (không còn bán)', 'Vợt E (không còn bán)'])
    expect(cuaHang.getChiTietSanPham).toHaveBeenCalledTimes(2)
    const lan2 = await muaLaiDon([mon('C', 1)], gio)
    expect(lan2.daThem).toBe(0)
    expect(lan2.thieu[0]).toContain('giỏ đã có đủ 1')
  })
})

describe('Đơn hàng của tôi lấy từ máy chủ', () => {
  it('máy mới chưa lưu đơn nào vẫn thấy đủ; đơn đã xóa ở máy chủ thì bỏ; giữ thông tin lưu lúc đặt', () => {
    nguoi = { id: 7 }
    ghiDonHang([{ maHoaDon: 'HD2', phuongThucThanhToan: 'Chuyển khoản', trangThai: 0 }, { maHoaDon: 'HD_DA_XOA', trangThai: 0 }])
    const ds = nhanDonTuMayChu([
      { maHoaDon: 'HD3', ngayTao: '2026-12-01T10:00:00', taiQuay: true, trangThai: 6, thanhTien: 500_000, chiTiet: [{ idSanPham: 1, maSpct: 'A', tenSanPham: 'Vợt', soLuong: 1, donGia: 500_000 }] },
      { maHoaDon: 'HD2', trangThai: 1, thanhTien: 300_000, idPhuongThucThanhToan: 2, daThanhToanDu: false, chiTiet: [] },
      { maHoaDon: 'HD1', trangThai: 7, thanhTien: 1, chiTiet: [] },
    ])
    expect(ds.map((d) => [d.maHoaDon, d.trangThai, d.trangThaiText])).toEqual([['HD3', 3, 'Hoàn thành'], ['HD2', 0, 'Chờ xác nhận'], ['HD1', 7, 'Hoàn tiền']])
    expect(ds[0].items[0]).toMatchObject({ sanPhamId: 1, maSpct: 'A', giaBan: 500_000 })
    expect(ds[1]).toMatchObject({ phuongThucThanhToan: 'Chuyển khoản', daThanhToanDu: false })
    expect(docDonHang().map((d) => d.maHoaDon)).toEqual(['HD3', 'HD2', 'HD1'])
  })
})

describe('Trang Gợi ý nhập hàng', () => {
  const d = (id, nhom, them = {}) => ({ id, ma: `SPCT${id}`, tenSanPham: `Vợt ${id}`, thuongHieu: 'Yonex', phanLoai: 'Đỏ · 4U', tonKho: 2, giaBan: 1_000_000, daBan: 10, banCuoi: '2026-12-01T10:00:00', conDuNgay: 6, nenNhap: 8, nhom, ...them })

  it('lọc theo nhóm và từ khóa không dấu, xuất Excel đúng phần đang lọc; đổi số ngày thì hỏi lại máy chủ', async () => {
    api.get.mockResolvedValue({ data: { soNgay: 30, duTru: 30, denNgay: '2026-12-26', ds: [d(1, 'GAP'), d(2, 'GAP', { tonKho: 0, conDuNgay: 0, nenNhap: 10, phanLoai: 'Xanh' }), d(3, 'KHONG_BAN', { daBan: 0, conDuNgay: null, nenNhap: 0, banCuoi: null })] } })
    w = mount(GoiYNhapHangPage, { attachTo: document.body })
    await flushPromises()
    expect(w.find('[data-testid="nh-tong"]').text()).toBe('3 biến thể, nên nhập tổng 18 sản phẩm')
    expect(w.find('[data-ma="SPCT2"]').text()).toContain('Đã hết')
    expect(w.find('[data-ma="SPCT3"]').text()).toContain('Chưa bán')
    await w.find('[data-nhom="GAP"]').trigger('click')
    expect(w.findAll('[data-ma]')).toHaveLength(2)
    await w.find('#nh-tim').setValue('do 4u')
    expect(w.findAll('[data-ma]').map((x) => x.attributes('data-ma'))).toEqual(['SPCT1'])
    await w.find('[data-testid="nh-xuat"]').trigger('click')
    expect(exportExcel.mock.calls[0][0].rows).toHaveLength(1)
    expect(api.get).toHaveBeenCalledWith('/thong-ke/goi-y-nhap-hang', { params: { soNgay: 90, duTru: 30 } })
  })

  it('nhóm Tồn chưa bán: mở form đợt giảm giá kèm đúng các biến thể đang lọc', async () => {
    api.get.mockResolvedValue({ data: { soNgay: 90, duTru: 30, ds: [d(1, 'GAP'), d(3, 'KHONG_BAN', { daBan: 0 }), d(4, 'KHONG_BAN', { daBan: 0, tenSanPham: 'Balo' })] } })
    w = mount(GoiYNhapHangPage, { attachTo: document.body })
    await flushPromises()
    expect(w.find('[data-testid="nh-tao-dot"]').exists()).toBe(false)
    await w.find('[data-nhom="KHONG_BAN"]').trigger('click')
    await w.find('[data-testid="nh-tao-dot"]').trigger('click')
    expect(push).toHaveBeenLastCalledWith({ path: '/dot-giam-gia/them', query: { bienThe: '3,4' } })
    await w.find('#nh-tim').setValue('balo')
    await w.find('[data-testid="nh-tao-dot"]').trigger('click')
    expect(push).toHaveBeenLastCalledWith({ path: '/dot-giam-gia/them', query: { bienThe: '4' } })
  })
})

describe('Trang Khách lâu chưa mua', () => {
  const k = (id, hoTen, them = {}) => ({ id, ma: `KH0${id}`, hoTen, sdt: `090100000${id}`, email: null, soDon: 2, chiTieu: 1_000_000, muaCuoi: '2026-08-01T10:00:00', soNgay: 147, ...them })

  it('lọc, xuất Excel và tạo phiếu đúng các khách đang thấy; đổi số ngày thì hỏi lại máy chủ', async () => {
    api.get.mockResolvedValue({ data: { soNgay: 90, denNgay: '2026-12-26', ds: [k(1, 'Trần Văn Hùng'), k(2, 'Lê Lan', { chiTieu: 500_000 })] } })
    w = mount(KhachLauChuaMuaPage, { attachTo: document.body })
    await flushPromises()
    expect(api.get).toHaveBeenCalledWith('/thong-ke/khach-lau-chua-mua', { params: { soNgay: 90 } })
    expect(w.find('[data-testid="klm-tong"]').text()).toBe('2 khách, trước đây đã chi tổng 1.500.000 ₫')
    await w.find('[data-testid="klm-tang"]').trigger('click')
    expect(push).toHaveBeenLastCalledWith({ path: '/phieu-giam-gia/them', query: { khach: '1,2' } })
    await w.find('#klm-tim').setValue('lan')
    expect(w.findAll('[data-khach]').map((x) => x.attributes('data-khach'))).toEqual(['2'])
    await w.find('[data-testid="klm-xuat"]').trigger('click')
    expect(exportExcel.mock.calls.at(-1)[0].rows.map((x) => x.ma)).toEqual(['KH02'])
    await w.find('#klm-tim').setValue('khong co ai')
    expect(w.find('[data-testid="klm-tang"]').attributes('disabled')).toBeDefined()
  })

  it('đọc danh sách id trên đường dẫn, bỏ giá trị hỏng', () => {
    expect(docDsId('3,5,abc,-1,0,5,2.5')).toEqual([3, 5])
    expect(docDsId(undefined)).toEqual([])
  })
})
