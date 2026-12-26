<script setup>
import { ref, onMounted, watch } from 'vue'
import { useRoute, RouterLink } from 'vue-router'
import { dungCaiDatVanChuyen } from '../../services/caiDatVanChuyen'
import { formatMoney } from '../../utils/format'

const route = useRoute()
// Chính sách giao hàng hiện theo cài đặt thật của quản lý: phí giao hàng mỗi đơn + ngưỡng miễn phí vận chuyển
const caiDatShip = dungCaiDatVanChuyen()
// 26/12: bỏ mục Bảo hành & Đổi trả, thời gian giao, đồng kiểm (cửa hàng không có, trang Chính sách đã bỏ từ 20/11)
const CAC_TAB = ['thanh-toan', 'mua-hang', 'chon-vot', 'cong-nghe']
const currentTab = ref('thanh-toan')

function syncTab() {
  // Link cũ trỏ tới mục đã bỏ (vd ?tab=bao-hanh) thì về mục đầu, không để trang trống
  if (route.query.tab) {
    const tab = String(route.query.tab)
    currentTab.value = CAC_TAB.includes(tab) ? tab : 'thanh-toan'
  }
}

onMounted(() => {
  syncTab()
})

watch(
  () => route.query.tab,
  () => {
    syncTab()
  },
)
</script>

<template>
  <div class="vnb-container py-4">
    <!-- Breadcrumb -->
    <nav aria-label="breadcrumb" class="mb-3">
      <ol class="breadcrumb small">
        <li class="breadcrumb-item"><RouterLink to="/shop" class="text-decoration-none">Trang chủ</RouterLink></li>
        <li class="breadcrumb-item active" aria-current="page">Hướng dẫn & Hỗ trợ</li>
      </ol>
    </nav>

    <!-- Header -->
    <div class="vnb-section-title-wrap mb-4">
      <h2 class="vnb-section-title">Trung Tâm Hướng Dẫn & Hỗ Trợ Khách Hàng</h2>
      <div class="vnb-title-underline"></div>
      <p class="text-muted small mt-2">Tất cả thông tin mua hàng, thanh toán, công nghệ sản phẩm và hướng dẫn chọn dụng cụ chuẩn xác</p>
    </div>

    <!-- Thanh Navigation Tabs Hướng Dẫn -->
    <div class="vnb-cat-tabs mb-4 rounded-3 border">
      <button
        class="vnb-cat-tab"
        :class="{ active: currentTab === 'thanh-toan' }"
        @click="currentTab = 'thanh-toan'"
      >
        <i class="bi bi-credit-card me-1"></i> Hướng Dẫn Thanh Toán
      </button>
      <button
        class="vnb-cat-tab"
        :class="{ active: currentTab === 'mua-hang' }"
        @click="currentTab = 'mua-hang'"
      >
        <i class="bi bi-cart-check me-1"></i> Hướng Dẫn Mua Hàng
      </button>
      <button
        class="vnb-cat-tab"
        :class="{ active: currentTab === 'chon-vot' }"
        @click="currentTab = 'chon-vot'"
      >
        <i class="bi bi-crosshair me-1"></i> Hướng Dẫn Chọn Vợt
      </button>
      <button
        class="vnb-cat-tab"
        :class="{ active: currentTab === 'cong-nghe' }"
        @click="currentTab = 'cong-nghe'"
      >
        <i class="bi bi-cpu me-1"></i> Công Nghệ Sản Phẩm
      </button>
    </div>

    <!-- 1. TAB HƯỚNG DẪN THANH TOÁN -->
    <div v-if="currentTab === 'thanh-toan'" class="card border-0 shadow-sm rounded-4 p-4 p-md-5 bg-white mb-5">
      <h4 class="fw-bold text-primary mb-4">Các Phương Thức Thanh Toán Tại FootStyle</h4>

      <div class="row g-4 mb-4">
        <!-- COD -->
        <div class="col-md-6">
          <div class="p-4 bg-light rounded-3 h-100 border">
            <div class="d-flex align-items-center gap-2 mb-2">
              <i class="bi bi-cash-stack text-success fs-3"></i>
              <h5 class="fw-bold text-dark mb-0">1. Thanh Toán Khi Nhận Hàng (COD)</h5>
            </div>
            <p class="small text-secondary mb-3">
              Quý khách nhận hàng tại nhà và trả tiền mặt cho nhân viên giao hàng.
            </p>
            <ul class="small text-muted ps-3 mb-0">
              <li>Không cần tài khoản ngân hàng.</li>
            </ul>
          </div>
        </div>

        <!-- Chuyển khoản QR -->
        <div class="col-md-6">
          <div class="p-4 bg-light rounded-3 h-100 border">
            <div class="d-flex align-items-center gap-2 mb-2">
              <i class="bi bi-qr-code-scan text-primary fs-3"></i>
              <h5 class="fw-bold text-dark mb-0">2. Chuyển Khoản Ngân Hàng (VietQR)</h5>
            </div>
            <p class="small text-secondary mb-3">
              Quét mã VietQR chuẩn Napas bằng bất kỳ ứng dụng ngân hàng nào (Vietcombank, MB, Techcombank, VPBank, MoMo,...). Hệ thống tự điền số tài khoản, số tiền và nội dung đơn hàng.
            </p>
            <ul class="small text-muted ps-3 mb-0">
              <li>Có 5 phút để quét mã; quá hạn chưa trả thì đơn tự hủy.</li>
              <li>Cửa hàng xác nhận đơn sau khi nhận được tiền.</li>
            </ul>
          </div>
        </div>

        <!-- Chỉ ghi hai phương thức hệ thống có thật (trước có quẹt thẻ POS, ví điện tử nhưng hệ thống không có). Mua tại cửa hàng: tiền mặt / chuyển khoản / kết hợp -->
      </div>

      <div class="p-3 bg-primary-subtle rounded-3 text-dark small border-start border-4 border-primary">
        <strong>Lưu ý bảo mật:</strong> FootStyle không bao giờ yêu cầu khách hàng cung cấp mã OTP ngân hàng hoặc mật khẩu cá nhân. Mọi thắc mắc về thanh toán vui lòng liên hệ Hotline: <strong>0977508430</strong>.
      </div>
    </div>

    <!-- 2. TAB HƯỚNG DẪN MUA HÀNG -->
    <div v-else-if="currentTab === 'mua-hang'" class="card border-0 shadow-sm rounded-4 p-4 p-md-5 bg-white mb-5">
      <h4 class="fw-bold text-primary mb-4">Quy Trình Mua Hàng Online 4 Bước Đơn Giản</h4>

      <div class="row g-4 mb-4">
        <div class="col-md-3">
          <div class="p-3 bg-light rounded-3 h-100 border">
            <h6 class="fw-bold text-dark">Bước 1: Chọn Sản Phẩm</h6>
            <p class="small text-secondary mb-0">Duyệt tìm sản phẩm qua thanh tìm kiếm hoặc danh mục, chọn phiên bản màu sắc, trọng lượng (3U/4U), chu vi cán (G5) rồi bấm "Thêm vào giỏ".</p>
          </div>
        </div>
        <div class="col-md-3">
          <div class="p-3 bg-light rounded-3 h-100 border">
            <h6 class="fw-bold text-dark">Bước 2: Điền Thông Tin Nhận Hàng</h6>
            <p class="small text-secondary mb-0">Vào Giỏ hàng bấm "Thanh toán", điền chính xác họ tên, số điện thoại (10 số) và địa chỉ nhận hàng (Tỉnh/Thành phố, Phường/Xã).</p>
          </div>
        </div>
        <div class="col-md-3">
          <div class="p-3 bg-light rounded-3 h-100 border">
            <h6 class="fw-bold text-dark">Bước 3: Chọn Phương Thức Thanh Toán</h6>
            <p class="small text-secondary mb-0">Lựa chọn hình thức thanh toán COD hoặc Chuyển khoản VietQR, nhập mã giảm giá (nếu có) rồi bấm "Đặt hàng".</p>
          </div>
        </div>
        <div class="col-md-3">
          <div class="p-3 bg-light rounded-3 h-100 border">
            <h6 class="fw-bold text-dark">Bước 4: Theo Dõi & Nhận Hàng</h6>
            <p class="small text-secondary mb-0">Theo dõi trạng thái ở trang Tra cứu đơn. Đơn COD thì trả tiền mặt cho nhân viên giao hàng khi nhận.</p>
          </div>
        </div>
      </div>

      <div class="p-3 bg-primary-subtle rounded-3 text-dark small border-start border-4 border-primary">
        <!-- Viết theo đúng cách hệ thống tính: phí giao hàng và ngưỡng miễn phí do quản lý cài đặt, không theo tỉnh -->
        <strong>Chính sách giao hàng:</strong>
        <template v-if="caiDatShip.mienPhiBat && caiDatShip.mienPhiTu > 0">
          Miễn phí vận chuyển toàn quốc cho đơn có tiền hàng từ <strong>{{ formatMoney(caiDatShip.mienPhiTu) }}</strong>.
        </template>
        <template v-if="caiDatShip.daTai">
          <template v-if="caiDatShip.phiGiaoHang > 0 && caiDatShip.tinhTheoKm">
            Phí giao hàng tính theo quãng đường từ cửa hàng: {{ formatMoney(caiDatShip.phiGiaoHang) }} cho {{ caiDatShip.kmCoBan }} km đầu,
            thêm {{ formatMoney(caiDatShip.phiMoiBuoc) }} mỗi {{ caiDatShip.buocKm }} km tiếp theo.
          </template>
          <template v-else-if="caiDatShip.phiGiaoHang > 0">Phí giao hàng tính theo nơi nhận, hiện rõ ở trang thanh toán.</template>
          <template v-else>Giao hàng miễn phí cho mọi đơn.</template>
        </template>
      </div>
    </div>

    <!-- 3. TAB HƯỚNG DẪN CHỌN VỢT -->
    <div v-else-if="currentTab === 'chon-vot'" class="card border-0 shadow-sm rounded-4 p-4 p-md-5 bg-white mb-5">
      <h4 class="fw-bold text-primary mb-4">Cẩm Nang Lựa Chọn Vợt Cầu Lông Cho Lông Thủ</h4>

      <div class="row g-4 mb-4">
        <div class="col-md-4">
          <div class="card h-100 border p-3 rounded-3 bg-light">
            <h6 class="fw-bold text-danger"><i class="bi bi-fire me-1"></i> Lối Chơi Tấn Công (Smash Uy Lực)</h6>
            <p class="small text-secondary mb-2">Đặc điểm: Thích đập cầu ghi điểm, làm chủ nhịp đấu bằng những pha đập cầu cắm sân.</p>
            <ul class="small text-dark mb-0 ps-3">
              <li>Điểm cân bằng: <strong>Nặng đầu (298 - 310mm)</strong></li>
              <li>Trọng lượng: 3U hoặc 4U</li>
              <li>Thân vợt: Cứng (Stiff) hoặc Trung bình</li>
              <li>Dòng gợi ý: <em>Yonex Astrox 88D / 100ZZ, Victor Thruster Ryuga, Lining Axforce 90</em></li>
            </ul>
          </div>
        </div>

        <div class="col-md-4">
          <div class="card h-100 border p-3 rounded-3 bg-light">
            <h6 class="fw-bold text-primary"><i class="bi bi-shield-shaded me-1"></i> Lối Chơi Công Thủ Toàn Diện</h6>
            <p class="small text-secondary mb-2">Đặc điểm: Điều cầu, bỏ nhỏ, thủ cầu chắc chắn và phản tạt bất ngờ chuyển trạng thái.</p>
            <ul class="small text-dark mb-0 ps-3">
              <li>Điểm cân bằng: <strong>Cân bằng (290 - 295mm)</strong></li>
              <li>Trọng lượng: 4U (80-84g)</li>
              <li>Thân vợt: Dẻo vừa (Medium)</li>
              <li>Dòng gợi ý: <em>Yonex Arcsaber 11 Pro, Lining Halbertec 8000, Victor Brave Sword 12</em></li>
            </ul>
          </div>
        </div>

        <div class="col-md-4">
          <div class="card h-100 border p-3 rounded-3 bg-light">
            <h6 class="fw-bold text-success"><i class="bi bi-lightning-charge-fill me-1"></i> Lối Chơi Tốc Độ / Phản Tạt Lưới</h6>
            <p class="small text-secondary mb-2">Đặc điểm: Đánh đôi tốc độ, tạt cầu chụp lưới nhanh chớp nhoáng.</p>
            <ul class="small text-dark mb-0 ps-3">
              <li>Điểm cân bằng: <strong>Nhẹ đầu (280 - 288mm)</strong></li>
              <li>Trọng lượng: 4U hoặc 5U (siêu nhẹ)</li>
              <li>Thân vợt: Dẻo (Flexible)</li>
              <li>Dòng gợi ý: <em>Yonex Nanoflare 800 / 1000Z, Lining Windstorm, Victor Auraspeed</em></li>
            </ul>
          </div>
        </div>
      </div>
    </div>

    <!-- 4. TAB CÔNG NGHỆ SẢN PHẨM -->
    <div v-else-if="currentTab === 'cong-nghe'" class="card border-0 shadow-sm rounded-4 p-4 p-md-5 bg-white mb-5">
      <h4 class="fw-bold text-primary mb-4">Các Công Nghệ Đột Phá Trên Sản Phẩm Cầu Lông</h4>

      <div class="row g-4 mb-4">
        <div class="col-md-6">
          <div class="p-3 bg-light rounded-3 border h-100">
            <h6 class="fw-bold text-primary mb-1">1. Khung Vợt Vuông ISOMETRIC™</h6>
            <p class="small text-secondary mb-0">
              Thiết kế đầu vợt hình vuông độc quyền của Yonex giúp mở rộng vùng điểm ngọt (Sweet Spot) lên thêm 7%, mang lại cảm giác tiếp xúc cầu chắc tay ngay cả khi đánh lệch tâm.
            </p>
          </div>
        </div>

        <div class="col-md-6">
          <div class="p-3 bg-light rounded-3 border h-100">
            <h6 class="fw-bold text-primary mb-1">2. Vật Liệu Carbon Namd & 2G-Namd</h6>
            <p class="small text-secondary mb-0">
              Các sợi carbon nano gắn trực tiếp vào ống nhựa giúp thân vợt linh hoạt uốn cong khi vung vợt và tích lũy năng lượng, sau đó bung mạnh tạo lực smash cầu cắm sân uy lực.
            </p>
          </div>
        </div>

        <div class="col-md-6">
          <div class="p-3 bg-light rounded-3 border h-100">
            <h6 class="fw-bold text-primary mb-1">3. Đũa Vợt Siêu Mỏng Super Slim Shaft</h6>
            <p class="small text-secondary mb-0">
              Thân vợt được thu gọn tối đa đường kính giúp xé gió nhanh hơn, giảm sức cản không khí, tăng tốc độ vung vợt và độ xoay linh hoạt của cổ tay trong các pha cầu tốc độ cao.
            </p>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
