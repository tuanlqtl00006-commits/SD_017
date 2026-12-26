import { ref } from 'vue'
import { HANG_CO_BAN, hangThanhVienService } from '../services/hangThanhVienService'

/**
 * Hạng của các khách để hiện ở danh sách khách hàng / màn bán quầy. Hạng chỉ là thông tin thêm: tải lỗi thì ẩn đi
 * (bat = false), không báo lỗi và không chặn việc đang làm.
 */
export function useHangThanhVien() {
  const bat = ref(false)
  const theoKhach = ref(new Map())
  let lan = 0

  async function tai() {
    const l = ++lan
    try {
      const d = await hangThanhVienService.tatCa()
      if (l !== lan) return
      theoKhach.value = new Map((Array.isArray(d?.khach) ? d.khach : []).map((k) => [k.idKhachHang, k]))
      bat.value = d?.bat === true
    } catch {
      if (l === lan) bat.value = false
    }
  }

  /** Khách chưa có đơn hoàn thành nào không nằm trong danh sách: hạng cơ bản, 0 điểm. */
  const hangCua = (idKhach) => theoKhach.value.get(idKhach) ?? HANG_CO_BAN

  return { bat, tai, hangCua }
}
