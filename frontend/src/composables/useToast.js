import { reactive } from 'vue'

const toasts = reactive([])
const timers = new Map()
let seq = 0

function remove(id) {
  const timer = timers.get(id)
  if (timer) {
    clearTimeout(timer)
    timers.delete(id)
  }
  const index = toasts.findIndex((t) => t.id === id)
  if (index !== -1) toasts.splice(index, 1)
}

function push(message, type = 'success', timeout = 3500, title = '') {
  const text = String(message ?? '').trim()
  if (!text) return
  const head = String(title ?? '').trim()
  // Chống hiện lặp thông báo giống hệt nhau khi nhiều sự kiện nổ cùng lúc
  const trung = toasts.find((t) => t.type === type && t.message === text && t.title === head)
  if (trung) {
    const cu = timers.get(trung.id)
    if (cu) clearTimeout(cu)
    if (timeout) timers.set(trung.id, setTimeout(() => remove(trung.id), timeout))
    return
  }
  const id = ++seq
  toasts.push({ id, message: text, type, title: head })
  if (timeout) timers.set(id, setTimeout(() => remove(id), timeout))
}

/** Thông báo nổi dùng chung. Hiển thị bởi <ToastHost /> trong MainLayout. */
export function useToast() {
  return {
    toasts,
    remove,
    // title (tùy chọn): dòng đậm phía trên nội dung, vd "Thành công!"
    success: (message, title = '', timeout = 3500) => push(message, 'success', timeout, title),
    error: (message, title = '', timeout = 5500) => push(message, 'error', timeout, title),
  }
}
