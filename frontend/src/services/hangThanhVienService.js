import api from './api'

// Hạng thành viên (backend HangThanhVienService): tính từ các đơn Hoàn thành, không lưu trong CSDL.
export const HANG_CO_BAN = Object.freeze({ maHang: 'THANH_VIEN', tenHang: 'Thành viên', chiTieu: 0, diem: 0, tongDon: 0 })
export const LOP_HANG = Object.freeze({ THANH_VIEN: 'ad-pill-gray', BAC: 'ad-pill-blue', VANG: 'ad-pill-amber', KIMCUONG: 'ad-pill-purple' })

export const hangThanhVienService = {
  /** { bat, khach: [{ idKhachHang, maHang, tenHang, chiTieu, diem, tongDon }] } - chỉ có khách đã có đơn hoàn thành. */
  async tatCa() {
    return (await api.get('/khach-hang/hang-thanh-vien')).data
  },
  /** Hạng của khách đang đăng nhập, kèm hạng kế tiếp và bảng các hạng. */
  async cuaToi() {
    return (await api.get('/khach/hang-thanh-vien')).data
  },
  /** Khách đổi điểm lấy phiếu; trả hạng / điểm mới kèm maPhieu. */
  async doiDiem(diem) {
    return (await api.post('/khach/hang-thanh-vien/doi-diem', { diem })).data
  },
  async xemCaiDat() {
    return (await api.get('/cai-dat/hang-thanh-vien')).data
  },
  async luuCaiDat(payload) {
    return (await api.put('/cai-dat/hang-thanh-vien', payload)).data
  },
  async tangPhieu() {
    return (await api.post('/cai-dat/hang-thanh-vien/tang-phieu')).data
  },
}
