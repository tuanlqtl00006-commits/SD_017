import { onBeforeUnmount, onMounted } from 'vue'
import { dangKetNoi, nghe } from '../services/suKien'
import { TRE_GOP_MS } from './useSuKien'

/** Chu kỳ tự cập nhật mặc định của các màn danh sách / chi tiết (review 05/11: dữ liệu tự cập nhật nhanh, không cần F5). */
export const CHU_KY_TU_CAP_NHAT_MS = 10_000
/** Màn có nghe kênh báo thay đổi (chuDe) và kênh đang sống: chỉ hỏi lại định kỳ thưa thế này để phòng sót. */
export const CHU_KY_DU_PHONG_MS = 60_000
/** Có tin thay đổi mà người dùng đang thao tác: cứ chừng này kiểm tra lại, thao tác xong thì tải. */
const CHO_THAO_TAC_MS = 1000

/** Người dùng đang thao tác thì KHÔNG tải ngầm (tránh đè form / hộp thoại / ô đang gõ). */
function dangThaoTac(oChanTai) {
  if (typeof document === 'undefined') return true
  if (document.visibilityState === 'hidden') return true
  if (document.querySelector('[aria-modal="true"]')) return true // đang mở hộp thoại (BaseModal...)
  const a = document.activeElement
  if (!a || !(a.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(a.tagName))) return false
  // Màn có ô nhập lưu riêng (tải lại không đè) tự chỉ ra ô nào mới phải chờ; không chỉ ra thì ô nào cũng chờ
  return oChanTai ? oChanTai(a) : true
}

/**
 * Tự gọi lại hàm tải dữ liệu (reload):
 *  - NGAY khi có tin thay đổi của các chủ đề `chuDe` (kênh báo thay đổi services/suKien.js: bán quầy, đặt online, đổi trạng thái đơn...);
 *  - khi người dùng quay lại tab trình duyệt;
 *  - và tải ngầm định kỳ mỗi `chuKyMs` (0 = tắt); màn có `chuDe` mà kênh đang sống thì chỉ 60 giây một lần để phòng sót.
 * Quy tắc tải ngầm (dùng chung cho mọi màn, đừng viết lại ở từng màn):
 *  - không tải khi tab ẩn, khi đang mở hộp thoại, khi con trỏ đang ở ô nhập, hoặc khi `coTheTai()` trả false (form của màn đang mở...);
 *    có tin thay đổi lúc đó thì chờ người dùng thao tác xong rồi tải (không bỏ mất tin);
 *  - lần tải trước chưa xong thì không gọi chồng (có tin mới trong lúc đang tải thì tải thêm một lần sau khi xong);
 *  - `reload` phải là bản tải NGẦM của màn: không hiện "Đang tải", không đổi trang / bộ lọc, có chống kết quả cũ đè kết quả mới.
 * minGapMs: khoảng cách tối thiểu giữa 2 lần tải (focus và visibilitychange hay nổ cùng lúc); tin thay đổi không bị giới hạn này.
 */
/** Khớp đường dẫn API vừa ghi với danh sách chủ đề màn đang nghe (tránh tải lại thừa các màn không liên quan). */
const CHU_DE_THEO_URL = [
  ['/ban-hang', ['hoa-don', 'ton-kho', 'giao-ca', 'phieu-giam-gia']],
  ['/hoa-don', ['hoa-don', 'ton-kho', 'giao-ca', 'phieu-giam-gia']],
  ['/cua-hang', ['hoa-don', 'ton-kho', 'giao-ca', 'phieu-giam-gia']],
  ['/khach/', ['khach-hang', 'hoa-don', 'ton-kho', 'phieu-giam-gia']],
  ['/san-pham', ['san-pham', 'ton-kho']],
  ['/bien-the-san-pham', ['san-pham', 'ton-kho']],
  ['/hinh-anh', ['san-pham']],
  ['/thuoc-tinh', ['san-pham']],
  ['/dot-giam-gia', ['giam-gia', 'san-pham']],
  ['/giam-gia', ['giam-gia', 'san-pham']],
  ['/phieu-giam-gia', ['phieu-giam-gia']],
  ['/khach-hang', ['khach-hang']],
  ['/dia-chi', ['khach-hang']],
  ['/nhan-vien', ['nhan-vien']],
  ['/vai-tro', ['nhan-vien']],
  ['/giao-ca', ['giao-ca']],
  ['/lich-lam-viec', ['lich-lam-viec', 'giao-ca']],
  ['/ca-lam-viec', ['lich-lam-viec', 'giao-ca']],
  ['/cai-dat', ['cai-dat']],
]

function urlLienQuan(url, chuDe) {
  if (!chuDe || !chuDe.length || !url) return true
  const p = String(url).toLowerCase()
  for (const [goc, ds] of CHU_DE_THEO_URL) {
    if (p.includes(goc)) return ds.some((c) => chuDe.includes(c))
  }
  return false
}

export function useAutoRefresh(reload, minGapMs = 3000, { chuKyMs = CHU_KY_TU_CAP_NHAT_MS, coTheTai = () => true, chuDe = null, oChanTai = null, chuKyDuPhongMs = null } = {}) {
  let lastRun = Date.now()
  let dangChay = false
  let taiThem = false
  let coTinKhiAn = false
  let hen = null
  let henGop = null
  let henCho = null
  let huyNghe = null
  let daRoi = false

  const duPhong = chuKyDuPhongMs ?? (chuKyMs !== CHU_KY_TU_CAP_NHAT_MS ? chuKyMs : CHU_KY_DU_PHONG_MS)

  async function chay(theoTin = false) {
    if (dangChay) {
      if (theoTin) taiThem = true
      return
    }
    clearTimeout(henCho)
    dangChay = true
    lastRun = Date.now()
    try {
      await reload()
    } catch {
      // tải ngầm lỗi (mất mạng tạm thời): giữ dữ liệu đang hiện, lần sau thử lại
    } finally {
      dangChay = false
      if (taiThem) {
        taiThem = false
        khiCoTin()
      }
    }
  }

  function khiCoTin() {
    clearTimeout(henCho)
    if (daRoi) return
    // Tab đang ẩn: KHÔNG tạo vòng lặp setTimeout mỗi 1 giây; chỉ đánh dấu để tải ngay lập tức khi người dùng quay lại tab
    if (typeof document !== 'undefined' && document.visibilityState === 'hidden') {
      coTinKhiAn = true
      return
    }
    if (dangThaoTac(oChanTai) || !coTheTai()) {
      henCho = setTimeout(khiCoTin, CHO_THAO_TAC_MS)
      return
    }
    coTinKhiAn = false
    chay(true)
  }

  function onBack() {
    if (document.visibilityState === 'hidden') return
    // Có tin thay đổi dữ liệu (tồn kho / hóa đơn / giá...) trong lúc tab ẩn -> cập nhật NGAY, không đợi minGapMs
    if (coTinKhiAn) {
      coTinKhiAn = false
      khiCoTin()
      return
    }
    if (Date.now() - lastRun < minGapMs) return
    if (dangThaoTac(oChanTai) || !coTheTai()) return
    chay()
  }

  function onLocalEvent(e) {
    if (!urlLienQuan(e?.detail?.url, chuDe)) return
    clearTimeout(henGop)
    henGop = setTimeout(khiCoTin, TRE_GOP_MS)
  }

  function dinhKy() {
    if (dangThaoTac(oChanTai) || !coTheTai()) return
    if (Date.now() - lastRun < minGapMs) return
    if (chuDe && dangKetNoi.value && Date.now() - lastRun < duPhong) return
    chay()
  }

  onMounted(() => {
    document.addEventListener('visibilitychange', onBack)
    window.addEventListener('focus', onBack)
    if (typeof window !== 'undefined') {
      window.addEventListener('footstyle:du-lieu-doi', onLocalEvent)
    }
    if (chuKyMs > 0) hen = setInterval(dinhKy, chuKyMs)
    if (chuDe) {
      huyNghe = nghe(chuDe, () => {
        clearTimeout(henGop)
        henGop = setTimeout(khiCoTin, TRE_GOP_MS)
      })
    }
  })
  onBeforeUnmount(() => {
    daRoi = true
    document.removeEventListener('visibilitychange', onBack)
    window.removeEventListener('focus', onBack)
    if (typeof window !== 'undefined') {
      window.removeEventListener('footstyle:du-lieu-doi', onLocalEvent)
    }
    clearInterval(hen)
    clearTimeout(henGop)
    clearTimeout(henCho)
    huyNghe?.()
  })
}
