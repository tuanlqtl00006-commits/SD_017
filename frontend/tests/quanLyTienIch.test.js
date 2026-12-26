// Tiện ích trang quản trị: Tìm nhanh (Ctrl+K), Hiệu quả phiếu giảm giá, trạng thái Trợ lý AI.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'

const { api, push, xuat } = vi.hoisted(() => ({ api: { get: vi.fn(), post: vi.fn() }, push: vi.fn(), xuat: vi.fn() }))
vi.mock('../src/services/api', () => ({ default: api }))
vi.mock('../src/utils/exportExcel', () => ({ exportExcel: xuat }))
vi.mock('vue-router', async (goc) => ({ ...(await goc()), useRouter: () => ({ push }) }))

import TimNhanh from '../src/components/common/TimNhanh.vue'
import HieuQuaPhieuPage from '../src/components/phieuGiamGia/HieuQuaPhieuPage.vue'
import CaiDatAiPage from '../src/components/caiDat/CaiDatAiPage.vue'

let w
beforeEach(() => {
  vi.clearAllMocks()
  document.body.innerHTML = ''
})
afterEach(() => {
  w?.unmount()
  vi.useRealTimers()
})

describe('Tìm nhanh', () => {
  const trang = [{ nhan: 'Quản lý hóa đơn', to: '/hoa-don', icon: 'x' }, { nhan: 'Phiếu giảm giá', to: '/phieu-giam-gia', icon: 'x' }]
  const muc = () => [...document.querySelectorAll('.tn-muc')].map((x) => x.dataset.to)
  const ctrlK = () => document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, cancelable: true }))
  async function go(chu) {
    const o = document.querySelector('[data-testid="tim-nhanh-o"]')
    o.value = chu
    o.dispatchEvent(new Event('input'))
    await vi.advanceTimersByTimeAsync(250)
    await flushPromises()
    return o
  }
  beforeEach(() => {
    vi.useFakeTimers()
    api.get.mockImplementation(async (url) => ({
      data: url === '/khach-hang' ? [{ id: 7, hoTen: 'Trần Văn Hùng', maKhachHang: 'KH07', sdt: '0901000007' }] : url === '/san-pham' ? [{ id: 3, ten: 'Vợt Hùng Vương', ma: 'SP03' }] : { content: [{ id: 960, maHoaDon: 'HD960', tenKhachHang: null }] },
    }))
  })

  it('Ctrl+K mở, gõ không dấu ra khách và sản phẩm, mũi tên + Enter đi tới đúng trang; chữ thường không hỏi hóa đơn', async () => {
    w = mount(TimNhanh, { props: { trang, laQuanLy: true }, attachTo: document.body })
    ctrlK()
    await flushPromises()
    expect(muc()).toEqual(['/hoa-don', '/phieu-giam-gia'])
    const o = await go('hung')
    expect(muc()).toEqual(['/khach-hang/7/sua', '/san-pham/3/sua'])
    expect(api.get.mock.calls.some((c) => c[0] === '/hoa-don')).toBe(false)
    o.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown' }))
    o.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flushPromises()
    expect(push).toHaveBeenCalledWith('/san-pham/3/sua')
    expect(document.querySelector('.tn-hop')).toBeNull()
  })

  it('nhân viên bán hàng: tìm được hóa đơn, không tải và không thấy sản phẩm (trang sửa chỉ Quản lý vào được)', async () => {
    w = mount(TimNhanh, { props: { trang }, attachTo: document.body })
    ctrlK()
    await flushPromises()
    await go('960')
    expect(muc()).toEqual(['/hoa-don/960'])
    await go('hung')
    expect(muc()).toEqual(['/khach-hang/7/sua'])
    expect(api.get.mock.calls.some((c) => c[0] === '/san-pham')).toBe(false)
  })
})

describe('Hiệu quả phiếu giảm giá', () => {
  const p = (id, soDon, them = {}) => ({ id, ma: `P${id}`, ten: `Phiếu ${id}`, caNhan: false, soLuong: 10, soDon, soKhach: soDon, doanhThu: soDon * 900_000, daGiam: soDon * 100_000, donTrungBinh: soDon ? 900_000 : 0, ...them })

  it('tóm tắt, mức giảm, lọc phiếu chưa có đơn; đổi khoảng ngày thì hỏi lại', async () => {
    api.get.mockResolvedValue({ data: { ds: [p(1, 2), p(2, 0)], coPhieu: { soDon: 2, daGiam: 200_000, donTrungBinh: 900_000 }, khongPhieu: { soDon: 6, donTrungBinh: 500_000 } } })
    w = mount(HieuQuaPhieuPage, { attachTo: document.body })
    await flushPromises()
    expect(api.get).toHaveBeenCalledWith('/thong-ke/hieu-qua-phieu', { params: {} })
    expect(w.find('[data-testid="hqp-tong"]').text()).toBe('2 / 8 đơn hoàn thành có dùng phiếu (25%), đã giảm tổng 200.000 ₫')
    expect(w.find('[data-ma="P1"]').text()).toContain('(10%)')
    expect(w.find('[data-ma="P2"]').text()).toContain('Chưa có')
    await w.find('#hqp-tim').setValue('p2')
    await w.find('[data-testid="hqp-xuat"]').trigger('click')
    expect(xuat.mock.calls[0][0].rows.map((x) => x.ma)).toEqual(['P2'])
  })
})

describe('Cài đặt Trợ lý AI', () => {
  it('chưa có khóa thì hướng dẫn; có khóa thì hiện số câu và lỗi, thử lại được', async () => {
    api.get.mockResolvedValue({ data: { bat: false, daDungHomNay: 0, toiDaMoiNgay: 100 } })
    w = mount(CaiDatAiPage)
    await flushPromises()
    expect(w.find('[data-testid="ai-huong-dan"]').text()).toContain('claude.properties')
    expect(w.find('[data-testid="ai-thu"]').exists()).toBe(false)
    w.unmount()

    const t = { bat: true, moHinh: 'claude-opus-5-6', daDungHomNay: 3, toiDaMoiNgay: 100, loi: 'Khóa API không đúng hoặc đã bị thu hồi.', loiLuc: '2026-12-26T03:00:00Z' }
    api.get.mockResolvedValue({ data: t })
    api.post.mockResolvedValue({ data: { ...t, loi: null, daDungHomNay: 4, chayDuocLuc: '2026-12-26T03:05:00Z' } })
    w = mount(CaiDatAiPage)
    await flushPromises()
    expect(w.find('[data-testid="ai-nhan"]').text()).toBe('Đang lỗi')
    expect(w.find('[data-testid="ai-loi"]').text()).toContain('Khóa API không đúng')
    await w.find('[data-testid="ai-thu"]').trigger('click')
    await flushPromises()
    expect(w.find('[data-testid="ai-nhan"]').text()).toBe('Đang chạy')
    expect(w.find('[data-testid="ai-luot"]').text()).toBe('4 / 100 câu')
  })
})
