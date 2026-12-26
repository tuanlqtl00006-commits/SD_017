// Yêu thích theo tài khoản: đồng bộ với máy chủ, mất mạng vẫn giữ, bật email; khối vận đơn GHN.
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'

const { api, cuaHang } = vi.hoisted(() => ({ api: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }, cuaHang: { getDanhSachSanPham: vi.fn() } }))
let nguoi = null
vi.mock('../src/services/api', () => ({ default: api }))
vi.mock('../src/services/cuaHangService', () => ({ cuaHangService: cuaHang }))
vi.mock('../src/services/phien', async (goc) => ({ ...(await goc()), layPhien: () => (nguoi ? { nguoiDung: nguoi } : null) }))

import { napSanPhamLuu, useSanPhamLuu } from '../src/composables/useSanPhamLuu'
import YeuThichView from '../src/views/client/YeuThichView.vue'
import VanDonGhn from '../src/components/hoaDon/VanDonGhn.vue'

// Máy chủ giả: danh sách theo tài khoản
let may
const tra = () => ({ data: { baoMail: may.baoMail, coEmail: true, ds: may.ds.map((x) => ({ ...x })) } })
beforeEach(async () => {
  vi.clearAllMocks()
  localStorage.clear()
  nguoi = null
  may = { ds: [], baoMail: false }
  api.get.mockImplementation(async () => tra())
  api.post.mockImplementation(async (_u, ds) => {
    may.ds = [...ds.filter((m) => !may.ds.some((x) => x.id === m.id)), ...may.ds]
    return tra()
  })
  api.put.mockImplementation(async (u, b) => {
    if (u.endsWith('/bao-mail')) may.baoMail = b.bat
    else if (!may.ds.some((x) => x.id === b.id)) may.ds.unshift(b)
    return tra()
  })
  api.delete.mockImplementation(async (u) => {
    may.ds = may.ds.filter((x) => x.id !== Number(u.split('/').pop()))
    return tra()
  })
  napSanPhamLuu()
})
const sp = (id, gia = 900_000) => ({ id, minPrice: gia, tongSoLuongTon: 5 })

describe('Yêu thích theo tài khoản', () => {
  it('chưa đăng nhập không gọi máy chủ; đăng nhập thì gộp lên, máy khác đăng nhập thấy đủ', async () => {
    const l = useSanPhamLuu()
    l.doiYeuThich(1, sp(1))
    await flushPromises()
    expect(api.put).not.toHaveBeenCalled()
    may.ds = [{ id: 9, gia: 500_000, het: false }]
    nguoi = { id: 7 }
    napSanPhamLuu()
    await flushPromises()
    expect(l.luu.yeuThich).toEqual([1, 9])
    localStorage.clear() // máy khác
    napSanPhamLuu()
    await flushPromises()
    expect(l.luu.yeuThich).toEqual([1, 9])
    expect(l.luu.lucLuu[1].gia).toBe(900_000)
  })

  it('bỏ ở máy khác thì máy này không gửi ngược lên; mất mạng lúc thêm thì lần sau gửi lại', async () => {
    nguoi = { id: 7 }
    napSanPhamLuu()
    const l = useSanPhamLuu()
    l.doiYeuThich(1, sp(1))
    await flushPromises()
    may.ds = [] // máy khác vừa bỏ
    napSanPhamLuu()
    await flushPromises()
    expect(l.luu.yeuThich).toEqual([])
    api.put.mockRejectedValueOnce(new Error('mất mạng'))
    l.doiYeuThich(2, sp(2))
    await flushPromises()
    expect(l.luu.yeuThich).toEqual([2])
    expect(may.ds).toEqual([])
    napSanPhamLuu()
    await flushPromises()
    expect(may.ds.map((x) => x.id)).toEqual([2])
  })

  it('bấm liên tiếp nhanh hơn máy chủ trả lời thì kết quả cuối vẫn đúng', async () => {
    nguoi = { id: 7 }
    napSanPhamLuu()
    const l = useSanPhamLuu()
    l.doiYeuThich(1, sp(1))
    l.doiYeuThich(2, sp(2))
    l.doiYeuThich(1)
    await flushPromises()
    expect(l.luu.yeuThich).toEqual([2])
    expect(may.ds.map((x) => x.id)).toEqual([2])
  })

  it('trang yêu thích: chưa đăng nhập thì mời đăng nhập, đăng nhập rồi bật được email; lỗi thì công tắc trở về', async () => {
    cuaHang.getDanhSachSanPham.mockResolvedValue([])
    const global = { stubs: { RouterLink: { template: '<a><slot /></a>' } } }
    let w = mount(YeuThichView, { global })
    await flushPromises()
    expect(w.find('[data-testid="yt-chua-dang-nhap"]').exists()).toBe(true)
    w.unmount()
    nguoi = { id: 7 }
    napSanPhamLuu()
    w = mount(YeuThichView, { global })
    await flushPromises()
    const o = w.find('[data-testid="yt-bao-mail"]')
    expect(o.element.checked).toBe(false)
    await o.setValue(true)
    await flushPromises()
    expect(may.baoMail).toBe(true)
    api.put.mockRejectedValueOnce(new Error('lỗi'))
    await o.setValue(false)
    await flushPromises()
    expect(o.element.checked).toBe(true)
    w.unmount()
  })
})

describe('Vận đơn GHN', () => {
  it('hiện mã, hành trình mới nhất trên cùng; lời nhắc xử lý chỉ cho nhân viên', () => {
    const vanDon = { ma: 'LADFYR', trangThai: 'delivery_fail', ten: 'Giao chưa thành công', canXuLy: true, link: 'https://x/?order_code=LADFYR', hanhTrinh: [{ ten: 'Chờ lấy', thoiGian: '2026-12-26T10:00:00' }, { ten: 'Giao chưa thành công', thoiGian: '2026-12-26T12:00:00' }] }
    const w = mount(VanDonGhn, { props: { vanDon } })
    expect(w.find('[data-testid="vd-ma"]').text()).toBe('LADFYR')
    expect(w.findAll('li')[0].text()).toContain('Giao chưa thành công')
    expect(w.find('[data-testid="vd-can-xu-ly"]').exists()).toBe(true)
    expect(mount(VanDonGhn, { props: { vanDon, choKhach: true } }).find('[data-testid="vd-can-xu-ly"]').exists()).toBe(false)
  })
})
