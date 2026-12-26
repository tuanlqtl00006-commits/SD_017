import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'

const { api } = vi.hoisted(() => ({ api: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock('../src/services/api', () => ({ default: api }))
vi.mock('../src/composables/useXacNhan', () => ({ hoiXacNhan: vi.fn(async () => true) }))
const vai = vi.hoisted(() => ({ quanLy: true }))
vi.mock('../src/composables/useAuth', () => ({ useAuth: () => ({ laQuanLy: { get value() { return vai.quanLy } } }) }))

import { chiNhanh, taiChiNhanh } from '../src/composables/useChiNhanh'
import ChuyenHangPage from '../src/components/chiNhanh/ChuyenHangPage.vue'
import LapPhieuChuyenModal from '../src/components/chiNhanh/LapPhieuChuyenModal.vue'
import TonKhoChiNhanhPage from '../src/components/chiNhanh/TonKhoChiNhanhPage.vue'
import ChiNhanhGiao from '../src/components/hoaDon/ChiNhanhGiao.vue'

const TON = {
  chiNhanh: [{ id: 1, ten: 'Cửa hàng chính', chinh: true }, { id: 2, ten: 'Chi nhánh 2', chinh: false }],
  ds: [
    { id: 11, ma: 'SPCT01', tenSanPham: 'Vợt A', phanLoai: 'Đỏ 4U', dangBan: true, tong: 12, dangChuyen: 0, ton: { 1: 12, 2: 0 } },
    { id: 12, ma: 'SPCT02', tenSanPham: 'Vợt B', phanLoai: 'Xanh 3U', dangBan: true, tong: 3, dangChuyen: 2, ton: { 1: 0, 2: 3 } },
  ],
}
const PHIEU = {
  id: 5, ma: 'CH01', idGui: 1, tenGui: 'Cửa hàng chính', idNhan: 2, tenNhan: 'Chi nhánh 2', trangThai: 1, nguoiTao: 'Quản lý', ngayTao: '2026-12-26T09:00:00',
  duocNhan: true, duocHuy: true, items: [{ idBienThe: 11, ma: 'SPCT01', ten: 'Vợt A', soLuong: 5, soLuongNhan: null }],
}
const g = { global: { stubs: { teleport: true } } }

beforeEach(() => {
  vi.clearAllMocks()
  vai.quanLy = true
  Object.assign(chiNhanh, { nhieu: true, id: 1, ten: 'Cửa hàng chính', ds: [] })
  api.get.mockImplementation(async (u) => ({ data: u === '/chuyen-hang' ? [PHIEU] : TON }))
})

describe('Chi nhánh', () => {
  it('tải lỗi hoặc máy chủ trả rỗng thì giữ như cũ, không làm hỏng màn', async () => {
    api.get.mockRejectedValueOnce(new Error('x'))
    await taiChiNhanh()
    api.get.mockResolvedValueOnce({})
    await taiChiNhanh()
    expect(chiNhanh.ten).toBe('Cửa hàng chính')
  })

  it('nhận thiếu phải ghi lý do rồi mới gửi', async () => {
    api.post.mockResolvedValue({ data: [{ ...PHIEU, trangThai: 2 }] })
    const w = mount(ChuyenHangPage, g)
    await flushPromises()
    await w.findAll('button').find((b) => b.text() === 'Nhận hàng').trigger('click')
    await w.find('input[aria-label="Số nhận SPCT01"]').setValue('4')
    await w.find('[data-testid="ch-xac-nhan"]').trigger('click')
    expect(w.text()).toContain('vui lòng ghi lý do')
    expect(api.post).not.toHaveBeenCalled()
    await w.find('#chp-ghi-chu').setValue('Gãy 1 cây')
    await w.find('[data-testid="ch-xac-nhan"]').trigger('click')
    await flushPromises()
    expect(api.post).toHaveBeenCalledWith('/chuyen-hang/5/nhan', { ghiChu: 'Gãy 1 cây', items: [{ idBienThe: 11, soLuong: 4 }] })
  })

  it('nhân viên không có nút Lập phiếu', async () => {
    vai.quanLy = false
    const w = mount(ChuyenHangPage, g)
    await flushPromises()
    expect(w.find('[data-testid="ch-lap"]').exists()).toBe(false)
  })

  it('lập phiếu: chỉ gợi ý món còn ở nơi gửi, chặn quá số còn', async () => {
    api.post.mockResolvedValue({ data: [PHIEU] })
    const w = mount(LapPhieuChuyenModal, g)
    await flushPromises()
    await w.find('#ch-tim').setValue('vợt')
    const goiY = w.find('[data-testid="ch-goi-y"]').findAll('button')
    expect(goiY).toHaveLength(1)
    await goiY[0].trigger('click')
    const so = w.find('input[aria-label="Số lượng SPCT01"]')
    await so.setValue('13')
    await w.find('[data-testid="ch-gui-phieu"]').trigger('click')
    expect(w.text()).toContain('Chỉ còn 12.')
    expect(api.post).not.toHaveBeenCalled()
    await so.setValue('5')
    await w.find('[data-testid="ch-gui-phieu"]').trigger('click')
    await flushPromises()
    expect(api.post).toHaveBeenCalledWith('/chuyen-hang', { idGui: 1, idNhan: 2, ghiChu: '', items: [{ idBienThe: 11, soLuong: 5 }] })
    expect(w.emitted('xong')).toBeTruthy()
  })

  it('tồn kho: hiện từng chi nhánh, món hết ghi Hết', async () => {
    const w = mount(TonKhoChiNhanhPage, g)
    await flushPromises()
    const o = w.find('tr[data-ma="SPCT01"]').findAll('td').map((t) => t.text())
    expect(o.slice(1)).toEqual(['12', 'Hết', '—', '12'])
  })

  it('hóa đơn: chỉ chọn được chi nhánh khi máy chủ cho đổi, đổi lỗi thì trả ô chọn về cũ', async () => {
    const cn = { id: 1, ten: 'Cửa hàng chính', daChon: false, duocDoi: true, luaChon: [{ id: 1, ten: 'Cửa hàng chính', du: false }, { id: 2, ten: 'Chi nhánh 2', du: true }] }
    const w = mount(ChiNhanhGiao, { props: { idHoaDon: 9, cn } })
    api.put.mockRejectedValueOnce(new Error('Đơn đã xác nhận'))
    await w.find('select').setValue('2')
    await flushPromises()
    expect(w.find('select').element.value).toBe('')
    api.put.mockResolvedValueOnce({ data: { hoaDon: {} } })
    await w.find('select').setValue('2')
    await flushPromises()
    expect(api.put).toHaveBeenLastCalledWith('/hoa-don/9/chi-nhanh', { idChiNhanh: 2 })
    expect(w.emitted('doi')).toHaveLength(1)
    await w.setProps({ cn: { id: 2, ten: 'Chi nhánh 2', daChon: true, duocDoi: false } })
    expect(w.find('select').exists()).toBe(false)
    expect(w.text()).toContain('Chi nhánh 2')
  })
})
