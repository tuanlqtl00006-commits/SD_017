import { reactive } from 'vue'
import api from '../services/api'

/**
 * Chi nhánh của người đang đăng nhập + danh sách chi nhánh đang mở, dùng chung cho các màn quản trị.
 * Khung quản trị (MainLayout) tải; các màn chỉ đọc. nhieu = false (chỉ có một cửa hàng) thì mọi màn như chưa có chi nhánh.
 */
export const chiNhanh = reactive({ nhieu: false, id: null, ten: '', ds: [] })

export async function taiChiNhanh() {
  try {
    const { data } = await api.get('/chi-nhanh/cua-toi')
    if (!data || typeof data !== 'object') return
    chiNhanh.nhieu = data.nhieu === true
    chiNhanh.id = data.id ?? null
    chiNhanh.ten = data.ten ?? ''
    chiNhanh.ds = Array.isArray(data.ds) ? data.ds : []
  } catch {
    // giữ như cũ, lần tự cập nhật sau tải lại
  }
}
