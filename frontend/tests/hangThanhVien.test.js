import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { DOMWrapper, flushPromises, mount } from '@vue/test-utils'

// Hạng thành viên: màn cài đặt (xem / sửa / tặng phiếu), nhãn hạng ở bán quầy và thẻ hạng ở trang tài khoản khách.
const { api } = vi.hoisted(() => ({ api: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock('../src/services/api', () => ({ default: api }))

import CaiDatHangPage from '../src/components/caiDat/CaiDatHangPage.vue'
import ChonKhach from '../src/components/banHang/ChonKhach.vue'
import HangThanhVienThe from '../src/components/khachHang/HangThanhVienThe.vue'

const body = () => new DOMWrapper(document.body)
const hang = (ma, ten, tuTien, phanTram, giamToiDa, extra = {}) => ({ ma, ten, tuTien, phanTram, giamToiDa, donToiThieu: 500_000, soKhach: 0, chuaNhan: 0, ...extra })
const caiDat = (extra = {}) => ({
  bat: true,
  soNgayHan: 30,
  xet12Thang: false,
  giaTriDiem: 100,
  tienMotDiem: 10_000,
  capNhatLuc: null,
  hang: [
    hang('BAC', 'Bạc', 5_000_000, 3, 100_000, { soKhach: 4, chuaNhan: 2 }),
    hang('VANG', 'Vàng', 15_000_000, 5, 200_000, { soKhach: 1, chuaNhan: 1 }),
    hang('KIMCUONG', 'Kim cương', 30_000_000, 8, 400_000),
  ],
  ...extra,
})
let w

beforeEach(() => {
  vi.clearAllMocks()
  document.body.innerHTML = ''
})
afterEach(() => w?.unmount())

async function bamXacNhan(chu) {
  await flushPromises()
  await body().findAll('[role="dialog"] button, [role="alertdialog"] button').find((b) => b.text().includes(chu)).trigger('click')
  await flushPromises()
}

describe('Cài đặt hạng thành viên', () => {
  async function mo(d = caiDat()) {
    api.get.mockResolvedValue({ data: d })
    w = mount(CaiDatHangPage, { attachTo: document.body })
    await flushPromises()
  }

  it('mở ra chỉ xem; sửa sai thì báo đúng ô và không gọi lưu', async () => {
    await mo()
    expect(w.find('[data-testid="ch-trang-thai"]').text()).toBe('Đang bật')
    expect(w.findAll('input')).toHaveLength(0)
    await w.find('[data-testid="ch-sua"]').trigger('click')
    expect(w.find('[data-testid="ch-luu"]').attributes('disabled')).toBeDefined()
    await w.find('#ch-VANG-tu').setValue('5000000')
    await w.find('#ch-BAC-pt').setValue('0')
    await w.find('#ch-KIMCUONG-max').setValue('600000')
    await w.find('form').trigger('submit')
    await flushPromises()
    expect(w.find('tr[data-hang="VANG"]').text()).toContain('Phải lớn hơn mức của hạng Bạc.')
    expect(w.find('tr[data-hang="BAC"]').text()).toContain('Phần trăm giảm từ 1 đến 100.')
    expect(w.find('tr[data-hang="KIMCUONG"]').text()).toContain('Giảm tối đa không được lớn hơn đơn tối thiểu.')
    expect(api.put).not.toHaveBeenCalled()
  })

  it('sửa đúng, xác nhận thì gửi số (không gửi chuỗi) rồi về chế độ xem', async () => {
    await mo()
    api.put.mockResolvedValue({ data: caiDat({ soNgayHan: 15 }) })
    await w.find('[data-testid="ch-sua"]').trigger('click')
    await w.find('#ch-han').setValue('15')
    await w.find('#ch-BAC-pt').setValue('4')
    await w.find('[data-testid="ch-tu-tang"]').trigger('click')
    await w.find('[data-testid="ch-12-thang"]').trigger('click')
    await w.find('#ch-diem').setValue('1010')
    await w.find('form').trigger('submit')
    await flushPromises()
    expect(w.text()).toContain('Mỗi điểm đổi được từ 0 đến 1.000 ₫')
    expect(api.put).not.toHaveBeenCalled()
    await w.find('#ch-diem').setValue('200')
    await w.find('form').trigger('submit')
    await bamXacNhan('Lưu')
    expect(api.put).toHaveBeenCalledTimes(1)
    const [url, goi] = api.put.mock.calls[0]
    expect(url).toBe('/cai-dat/hang-thanh-vien')
    expect(goi).toMatchObject({ bat: true, tuTang: true, xet12Thang: true, giaTriDiem: 200, soNgayHan: 15 })
    expect(goi.hang[0]).toEqual({ ma: 'BAC', tuTien: 5_000_000, phanTram: 4, giamToiDa: 100_000, donToiThieu: 500_000 })
    expect(w.find('[data-testid="ch-sua"]').exists()).toBe(true)
  })

  it('tặng phiếu: hỏi lại trước, bấm Hủy thì không gọi; không còn ai thì khóa nút; tắt hạng thì ẩn', async () => {
    await mo()
    api.post.mockResolvedValue({ data: { tongKhach: 3, phieu: [{ maPhieu: 'HVBAC2612' }] } })
    const nut = w.find('[data-testid="ch-tang-phieu"]')
    expect(nut.text()).toContain('Tặng phiếu cho 3 khách')
    await nut.trigger('click')
    await flushPromises()
    expect(body().text()).toContain('Bạc 2 khách, Vàng 1 khách')
    await bamXacNhan('Hủy')
    expect(api.post).not.toHaveBeenCalled()
    await nut.trigger('click')
    await bamXacNhan('Tặng phiếu')
    expect(api.post).toHaveBeenCalledWith('/cai-dat/hang-thanh-vien/tang-phieu')
    w.unmount()
    const het = caiDat()
    het.hang.forEach((h) => (h.chuaNhan = 0))
    await mo(het)
    expect(w.find('[data-testid="ch-tang-phieu"]').attributes('disabled')).toBeDefined()
    w.unmount()
    await mo(caiDat({ bat: false }))
    expect(w.find('[data-testid="ch-tang"]').exists()).toBe(false)
  })
})

describe('Nhãn hạng ở bán quầy', () => {
  const khach = { id: 7, ma: 'KH07', hoTen: 'Khách Bảy', sdt: '0900000007' }

  it('khách đang chọn có nhãn hạng; tải lỗi hoặc đang tắt thì ẩn, vẫn bán được', async () => {
    api.get.mockResolvedValue({ data: { bat: true, khach: [{ idKhachHang: 7, maHang: 'VANG', tenHang: 'Vàng', diem: 1500, tongDon: 3 }] } })
    w = mount(ChonKhach, { props: { khach } })
    await flushPromises()
    expect(w.find('[data-testid="hang-pill"]').text()).toBe('Vàng')
    await w.setProps({ khach: { ...khach, id: 8 } })
    await flushPromises()
    expect(w.find('[data-testid="hang-pill"]').text()).toBe('Thành viên')
    api.get.mockRejectedValue(new Error('lỗi'))
    await w.setProps({ khach })
    await flushPromises()
    expect(w.find('[data-testid="hang-pill"]').exists()).toBe(false)
    expect(w.text()).toContain('Khách Bảy')
  })
})

describe('Thẻ hạng ở trang tài khoản', () => {
  const cuaToi = { bat: true, maHang: 'BAC', tenHang: 'Bạc', chiTieu: 6_000_000, diem: 600, tongDon: 2, tienMotDiem: 10_000, tiepTheo: { tenHang: 'Vàng', tuTien: 15_000_000, conThieu: 9_000_000 }, cacHang: caiDat().hang }

  it('hiện điểm và số tiền còn thiếu; hạng cao nhất thì báo cao nhất; tắt thì không hiện', async () => {
    api.get.mockResolvedValue({ data: cuaToi })
    w = mount(HangThanhVienThe)
    await flushPromises()
    expect(w.text()).toContain('600 điểm')
    expect(w.find('[data-testid="the-hang-tiep"]').text()).toMatch(/Mua thêm 9\.000\.000.*để lên hạng Vàng/)
    expect(w.find('[role="progressbar"]').attributes('aria-valuenow')).toBe('40')
    w.unmount()
    api.get.mockResolvedValue({ data: { ...cuaToi, tiepTheo: null } })
    w = mount(HangThanhVienThe)
    await flushPromises()
    expect(w.find('[data-testid="the-hang-tiep"]').text()).toBe('Bạn đang ở hạng cao nhất.')
    w.unmount()
    api.get.mockResolvedValue({ data: { bat: false } })
    w = mount(HangThanhVienThe)
    await flushPromises()
    expect(w.find('[data-testid="the-hang"]').exists()).toBe(false)
  })

  it('đổi điểm: chỉ mức đủ điểm bấm được, hỏi lại trước, xong thì hiện mã phiếu và số điểm còn lại', async () => {
    const goi = (con) => [500, 1000, 2000].map((diem) => ({ diem, giam: diem * 100, donToiThieu: diem * 1000, duDiem: con >= diem }))
    const doi = (con, daDoi) => ({ diemDaDoi: daDoi, diemConLai: con, giaTriDiem: 100, soNgayHan: 30, goi: goi(con) })
    api.get.mockResolvedValue({ data: { ...cuaToi, doiDiem: doi(600, 0) } })
    api.post.mockResolvedValue({ data: { ...cuaToi, doiDiem: doi(100, 500), maPhieu: 'DIEM500K7N1' } })
    w = mount(HangThanhVienThe, { attachTo: document.body, global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } } })
    await flushPromises()
    const nut = (d) => w.find(`[data-diem="${d}"]`)
    expect(nut(1000).attributes('disabled')).toBeDefined()
    await nut(500).trigger('click')
    await bamXacNhan('Hủy')
    expect(api.post).not.toHaveBeenCalled()
    await nut(500).trigger('click')
    await bamXacNhan('Đổi điểm')
    expect(api.post).toHaveBeenCalledWith('/khach/hang-thanh-vien/doi-diem', { diem: 500 })
    expect(w.find('[data-testid="phieu-vua-doi"]').text()).toContain('DIEM500K7N1')
    expect(w.find('[data-testid="diem-con"]').text()).toBe('100 điểm')
    expect(nut(500).attributes('disabled')).toBeDefined()
    w.unmount()
    api.get.mockResolvedValue({ data: { ...cuaToi, doiDiem: null } })
    w = mount(HangThanhVienThe)
    await flushPromises()
    expect(w.find('[data-testid="doi-diem"]').exists()).toBe(false)
  })
})
