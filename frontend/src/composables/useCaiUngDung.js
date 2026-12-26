import { ref } from 'vue'

/*
 * Nút "Cài ứng dụng": Chrome / Edge báo sự kiện beforeinstallprompt khi web cài được (https hoặc localhost, chưa cài). Giữ sự kiện lại để
 * mở hộp cài khi khách bấm. Safari trên iPhone không có sự kiện này, khách dùng Chia sẻ > Thêm vào Màn hình chính.
 */
const suKien = ref(null)
if (typeof window !== 'undefined') {
  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault()
    suKien.value = e
  })
  window.addEventListener('appinstalled', () => (suKien.value = null))
}

export function useCaiUngDung() {
  async function cai() {
    const e = suKien.value
    suKien.value = null // mỗi sự kiện chỉ mở hộp cài được một lần
    await e?.prompt()
  }
  return { caiDuoc: suKien, cai }
}
