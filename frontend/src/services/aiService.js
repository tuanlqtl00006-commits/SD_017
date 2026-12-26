import api from './api'

// Claude API ở backend (/api/ai, chỉ Quản lý). Khóa nằm trong claude.properties trên máy chủ, giao diện không bao giờ thấy khóa.
export const aiService = {
  trangThai: async () => (await api.get('/ai/trang-thai')).data,
  thu: async () => (await api.post('/ai/thu')).data,
  vietMoTa: async (thongTin) => (await api.post('/ai/mo-ta-san-pham', thongTin)).data,
}
