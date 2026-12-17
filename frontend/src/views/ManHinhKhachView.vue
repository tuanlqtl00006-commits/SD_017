<script setup>
// Màn hình khách hàng ở quầy: thiết kế đồng bộ theo bố cục màn "Bán hàng tại quầy" (Giỏ hàng dạng bảng + Giao hàng bên trái;
// Khách hàng + Thông tin đơn hàng + QR chuyển khoản bên phải), nhưng chỉ hiển thị thông tin chung cho khách xem và ẩn toàn bộ thao tác nhân viên.
// Dữ liệu do màn bán hàng gửi sang (utils/manHinhKhach.js), cập nhật ngay khi nhân viên thao tác.
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { docManHinhKhach, guiLenhTuManKhach, ngheManHinhKhach } from '../utils/manHinhKhach'
import { formatMoney, formatNgayGio } from '../utils/format'

const du = ref(docManHinhKhach())
let huyNghe = null
onMounted(() => {
  document.title = 'Màn hình khách hàng - FootStyle'
  huyNghe = ngheManHinhKhach((b) => {
    if (b) du.value = b
  })
  // Yêu cầu màn quầy gửi ngay trạng thái hiện tại để hai màn hình luôn đồng bộ song song
  guiLenhTuManKhach({ loai: 'YEU_CAU_DONG_BO' })
})
onBeforeUnmount(() => huyNghe?.())

const dong = computed(() => du.value?.dong ?? [])
const laHoaDonHoanTat = computed(() => du.value?.loai === 'HOA_DON_HOAN_TAT' && !!du.value?.maHoaDon)
const coDon = computed(() => !laHoaDonHoanTat.value && !!du.value?.maHoaDon && dong.value.length > 0)
const tongSoLuong = computed(() => dong.value.reduce((t, d) => t + (Number(d.soLuong) || 0), 0))
const coThongTinGiao = computed(() => {
  const nn = du.value?.nguoiNhan
  return !!du.value?.giaoHang && !!(nn?.hoTen || nn?.sdt || nn?.diaChi)
})
// Các dòng tiền cùng tên, cùng thứ tự với khối "Thông tin đơn hàng" ở quầy (dòng tổng hiện to riêng)
const dongTien = computed(() => (du.value?.tienDon ?? []).filter((d) => d.khoa !== 'tong-thanh-toan'))
function chuTien(d) {
  if (d.khoa === 'phi-van-chuyen') return d.so === null ? 'Chưa tính' : d.so ? `+${formatMoney(d.so)}` : 'Miễn phí'
  if (d.khoa === 'phieu') return d.so ? `-${formatMoney(d.so)}` : 'Không dùng phiếu'
  return `${d.dau === '-' ? '-' : ''}${formatMoney(d.so)}`
}
const cumThongTin = (s) => String(s || '').split(' · ')

function dongHoaDonHoanTat() {
  du.value = null
  guiLenhTuManKhach({ loai: 'DONG_HOA_DON_HOAN_TAT' })
}
</script>

<template>
  <div class="mk">
    <!-- Header giống thanh tiêu đề quản trị FootStyle (ẩn menu/thao tác nhân viên) -->
    <header class="mk-dau">
      <div class="mk-dau-trai">
        <img src="/logo.png" :alt="du?.tenCuaHang || 'FootStyle'" class="mk-logo" />
        <div class="mk-dau-chu">
          <span class="mk-dau-tieu-de">Bán hàng tại quầy</span>
          <span class="mk-dau-phu">Màn hình hiển thị khách hàng</span>
        </div>
      </div>
      <div v-if="du?.maHoaDon" class="mk-ma" data-testid="mk-ma">
        <i class="bi bi-receipt" aria-hidden="true"></i>
        <span>Hóa đơn <b>{{ du.maHoaDon }}</b></span>
      </div>
    </header>

    <!-- Hóa đơn vừa thanh toán thành công: bố cục 2 cột rộng đồng bộ với màn bán hàng, tận dụng hết màn hình khách -->
    <main v-if="laHoaDonHoanTat" class="mk-hoan-tat" data-testid="mk-hoa-don-hoan-tat">
      <!-- Banner chúc mừng toàn chiều rộng -->
      <section class="ad-card mk-bl-banner">
        <div class="mk-bl-dau-trai">
          <span class="mk-bl-icon" aria-hidden="true"><i class="bi bi-check-circle-fill"></i></span>
          <div>
            <div class="mk-bl-tieu-de-hang">
              <h1 class="mk-bl-tieu-de">Thanh toán thành công!</h1>
              <span class="mk-bl-badge-ok"><i class="bi bi-patch-check-fill" aria-hidden="true"></i> Đã hoàn tất</span>
            </div>
            <p class="mk-bl-phu">
              Cảm ơn quý khách đã mua sắm tại <b>{{ du.tenCuaHang || 'FootStyle' }}</b>. Vui lòng kiểm tra lại hóa đơn và sản phẩm trước khi rời quầy.
            </p>
          </div>
        </div>
        <button type="button" class="ad-btn mk-bl-nut-cho" data-testid="mk-dong-bien-lai" @click="dongHoaDonHoanTat">
          <i class="bi bi-house" aria-hidden="true"></i> Về màn hình chờ
        </button>
      </section>

      <!-- Bố cục 2 cột đầy màn hình (trái: Thông tin hóa đơn + Bảng sản phẩm; phải: Chi tiết thanh toán + Mã tra cứu QR) -->
      <div class="mk-bl-luoi">
        <div class="mk-bl-trai">
          <!-- Thông tin chung hóa đơn -->
          <section class="ad-card mk-khoi">
            <div class="mk-tieu-de-hang">
              <h2 class="mk-tieu-de m-0"><i class="bi bi-file-earmark-text" aria-hidden="true"></i> Thông tin hóa đơn</h2>
              <span class="mk-loai-don" :class="{ 'is-giao': du.giaoHang }">
                <i :class="du.giaoHang ? 'bi bi-truck' : 'bi bi-shop'" aria-hidden="true"></i>
                {{ du.giaoHang ? 'Giao hàng tận nơi' : 'Nhận tại cửa hàng' }}
              </span>
            </div>
            <div class="mk-bl-meta">
              <div><span>Mã hóa đơn</span><b>{{ du.maHoaDon }}</b></div>
              <div v-if="du.thoiGian"><span>Thời gian</span><b>{{ formatNgayGio(du.thoiGian) }}</b></div>
              <div><span>Khách hàng</span><b>{{ du.tenKhach || 'Khách lẻ' }}<template v-if="du.sdtKhach"> · {{ du.sdtKhach }}</template></b></div>
              <div v-if="du.tenNhanVien"><span>Nhân viên thu ngân</span><b>{{ du.tenNhanVien }}</b></div>
              <div v-if="du.phuongThuc"><span>Phương thức thanh toán</span><b>{{ du.phuongThuc }}</b></div>
              <div><span>Số lượng mua</span><b>{{ dong.length }} sản phẩm · {{ tongSoLuong }} món</b></div>
            </div>

            <div v-if="coThongTinGiao" class="mk-bl-giao">
              <i class="bi bi-truck" aria-hidden="true"></i>
              <span>
                Giao tới: <b>{{ du.nguoiNhan.hoTen }}</b>
                <template v-if="du.nguoiNhan.sdt"> · {{ du.nguoiNhan.sdt }}</template>
                <template v-if="du.nguoiNhan.diaChi"> — {{ du.nguoiNhan.diaChi }}</template>
              </span>
            </div>
          </section>

          <!-- Bảng sản phẩm đã mua (giãn đều chiếm phần còn lại của cột trái) -->
          <section class="ad-card mk-card mk-bl-sp-card">
            <header class="ad-list-head mk-gio-dau">
              <div class="ad-card-head">
                <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-bag-check"></i></span>
                <h2 class="ad-card-title">Sản phẩm đã mua</h2>
                <span class="ad-pill ad-pill-blue">{{ dong.length }} sản phẩm · {{ tongSoLuong }} món</span>
              </div>
            </header>

            <div class="ad-table-wrap mk-bl-bang">
              <div class="ad-table-scroll">
                <table class="ad-table mk-gio">
                  <thead>
                    <tr>
                      <th class="ad-col-stt">STT</th>
                      <th class="text-center mk-cot-anh">Ảnh</th>
                      <th>Sản phẩm</th>
                      <th>Phân loại</th>
                      <th class="text-end">Đơn giá</th>
                      <th class="text-center">SL</th>
                      <th class="text-end">Thành tiền</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="(d, i) in dong" :key="d.id || i" data-testid="mk-bl-dong">
                      <td class="ad-col-stt">{{ i + 1 }}</td>
                      <td class="text-center">
                        <span class="mk-dong-anh">
                          <img v-if="d.anh" :src="d.anh" :alt="d.ten" />
                          <i v-else class="bi bi-image" aria-hidden="true"></i>
                          <span v-if="d.phanTramGiam > 0" class="mk-giam-anh">-{{ d.phanTramGiam }}%</span>
                        </span>
                      </td>
                      <td class="mk-cot-ten">
                        <span class="fw-semibold d-block">{{ d.ten }}</span>
                        <small v-if="d.ma" class="ad-code">{{ d.ma }}</small>
                      </td>
                      <td class="text-muted">{{ d.phanLoai || '—' }}</td>
                      <td class="text-end ad-nowrap">
                        <div class="fw-medium">{{ formatMoney(d.donGia) }}</div>
                        <small v-if="d.giaGoc > d.donGia" class="d-block text-muted"><s>{{ formatMoney(d.giaGoc) }}</s></small>
                      </td>
                      <td class="text-center">
                        <span class="mk-sl-badge">{{ d.soLuong }}</span>
                      </td>
                      <td class="text-end fw-semibold ad-nowrap mk-thanh-tien">{{ formatMoney(d.donGia * d.soLuong) }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>

            <div class="mk-bl-cam-on">
              <i class="bi bi-shield-check" aria-hidden="true"></i>
              <span>Quý khách vui lòng giữ lại hóa đơn hoặc mã <b>{{ du.maHoaDon }}</b> để được hỗ trợ đổi trả & bảo hành chính hãng tại <b>{{ du.tenCuaHang || 'FootStyle' }}</b>.</span>
            </div>
          </section>
        </div>

        <aside class="mk-bl-phai">
          <!-- Thẻ chi tiết thanh toán -->
          <section class="ad-card mk-khoi mk-bl-tt-card">
            <div class="mk-tieu-de-hang">
              <h2 class="mk-tieu-de m-0"><i class="bi bi-receipt-cutoff" aria-hidden="true"></i> Chi tiết thanh toán</h2>
              <span class="mk-bl-pill-paid">Đã thanh toán</span>
            </div>

            <div v-if="du.phieu" class="mk-phieu">
              <i class="bi bi-ticket-perforated" aria-hidden="true"></i>
              <span>
                Đã áp dụng phiếu <b>{{ du.phieu.ma }}</b> <span class="mk-lien">(giảm <b>{{ formatMoney(du.phieu.giam) }}</b>)</span>
                <small v-if="du.phieu.thongTin" class="mk-phieu-tt"><template v-for="(t, i) in cumThongTin(du.phieu.thongTin)" :key="i">{{ i ? ' · ' : '' }}<span class="mk-lien">{{ t }}</span></template></small>
              </span>
            </div>

            <dl class="mk-dong-tien">
              <div v-for="d in dongTien" :key="d.khoa">
                <dt>{{ d.nhan }}</dt>
                <dd :class="{ 'mk-giam': d.dau === '-' && d.so, 'mk-free': d.khoa === 'phi-van-chuyen' && d.so === 0 }">{{ chuTien(d) }}</dd>
              </div>
            </dl>

            <div class="mk-phai-tra mk-bl-phai-tra">
              <span>Tổng thanh toán</span>
              <strong data-testid="mk-bl-tong">{{ formatMoney(du.tongThanhToan) }}</strong>
            </div>

            <dl class="mk-bl-chi-tiet-tt">
              <div v-if="Number(du.tienMat) > 0"><dt>Tiền mặt khách đưa</dt><dd>{{ formatMoney(du.tienMat) }}</dd></div>
              <div v-if="Number(du.chuyenKhoan) > 0"><dt>Đã chuyển khoản</dt><dd>{{ formatMoney(du.chuyenKhoan) }}</dd></div>
              <div v-if="Number(du.tienThua) > 0" class="mk-bl-thua"><dt>Tiền thừa trả khách</dt><dd>{{ formatMoney(du.tienThua) }}</dd></div>
              <div v-if="du.maGiaoDich"><dt>Mã giao dịch</dt><dd class="mk-qr-stk">{{ du.maGiaoDich }}</dd></div>
              <div v-if="du.ghiChu"><dt>Ghi chú</dt><dd>{{ du.ghiChu }}</dd></div>
            </dl>

            <div v-if="du.qrHoaDon" class="mk-bl-qr-box">
              <img :src="du.qrHoaDon" :alt="`Mã QR hóa đơn ${du.maHoaDon}`" class="mk-bl-qr-img" />
              <div class="mk-bl-qr-chu">
                <span class="mk-bl-qr-nhan">Mã QR tra cứu hóa đơn</span>
                <b class="mk-bl-qr-ma">{{ du.maHoaDon }}</b>
                <small>Quét mã để đối chiếu nhanh thông tin đơn hàng khi cần hỗ trợ.</small>
              </div>
            </div>
          </section>
        </aside>
      </div>
    </main>

    <!-- Nội dung chính: cùng bố cục 2 cột giống BanHangPage.vue (trái: Giỏ hàng + Giao hàng; phải: Khách hàng + Thông tin đơn hàng) -->
    <main v-else-if="coDon" class="mk-luoi">
      <!-- Cột trái -->
      <div class="mk-trai">
        <!-- Thẻ Giỏ hàng (chỉ đọc, ẩn nút quét/chọn SP, nút +/-, tồn kho, nút xóa) -->
        <section class="ad-card mk-card" aria-labelledby="mk-gio">
          <header class="ad-list-head mk-gio-dau">
            <div class="ad-card-head">
              <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-cart3"></i></span>
              <h2 id="mk-gio" class="ad-card-title">Giỏ hàng</h2>
              <span class="ad-pill ad-pill-blue">{{ dong.length }} sản phẩm · {{ tongSoLuong }} món</span>
            </div>
          </header>

          <div class="ad-table-wrap">
            <div class="ad-table-scroll">
              <table class="ad-table mk-gio">
                <thead>
                  <tr>
                    <th class="ad-col-stt">STT</th>
                    <th class="text-center mk-cot-anh">Ảnh</th>
                    <th>Sản phẩm</th>
                    <th>Phân loại</th>
                    <th>Đơn giá</th>
                    <th class="text-center">Số lượng</th>
                    <th class="text-end">Thành tiền</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(d, i) in dong" :key="d.id" data-testid="mk-dong">
                    <td class="ad-col-stt">{{ i + 1 }}</td>
                    <td class="text-center">
                      <span class="mk-dong-anh">
                        <img v-if="d.anh" :src="d.anh" :alt="d.ten" />
                        <i v-else class="bi bi-image" aria-hidden="true"></i>
                        <span v-if="d.phanTramGiam > 0" class="mk-giam-anh">-{{ d.phanTramGiam }}%</span>
                      </span>
                    </td>
                    <td class="mk-cot-ten">
                      <span class="fw-semibold d-block">{{ d.ten }}</span>
                      <small v-if="d.ma" class="ad-code">{{ d.ma }}</small>
                    </td>
                    <td class="text-muted">{{ d.phanLoai || '—' }}</td>
                    <td class="ad-nowrap">
                      <div class="fw-medium">{{ formatMoney(d.donGia) }}</div>
                      <small v-if="d.giaGoc > d.donGia" class="text-muted"><s>{{ formatMoney(d.giaGoc) }}</s></small>
                    </td>
                    <td class="text-center ad-nowrap">
                      <span class="mk-sl-badge">{{ d.soLuong }}</span>
                      <small class="mk-sl-chi-tiet d-block text-muted">{{ d.soLuong }} × {{ formatMoney(d.donGia) }}</small>
                    </td>
                    <td class="text-end fw-semibold ad-nowrap mk-thanh-tien">{{ formatMoney(d.donGia * d.soLuong) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <!-- Thẻ Thông tin giao hàng (chỉ đọc, chỉ hiện khi đơn bật giao hàng) -->
        <section v-if="coThongTinGiao" class="ad-card mk-khoi">
          <h3 class="mk-tieu-de"><i class="bi bi-truck" aria-hidden="true"></i> Thông tin giao hàng</h3>
          <dl class="mk-thong-tin-nho">
            <div v-if="du.nguoiNhan.hoTen">
              <dt>Người nhận</dt>
              <dd>{{ du.nguoiNhan.hoTen }}</dd>
            </div>
            <div v-if="du.nguoiNhan.sdt">
              <dt>Số điện thoại</dt>
              <dd>{{ du.nguoiNhan.sdt }}</dd>
            </div>
            <div v-if="du.nguoiNhan.diaChi">
              <dt>Địa chỉ giao</dt>
              <dd>{{ du.nguoiNhan.diaChi }}</dd>
            </div>
          </dl>
        </section>
      </div>

      <!-- Cột phải -->
      <aside class="mk-phai">
        <!-- Thẻ Khách hàng (chỉ đọc, ẩn ô tìm kiếm & nút thêm khách) -->
        <section class="ad-card mk-khoi">
          <h3 class="mk-tieu-de"><i class="bi bi-person" aria-hidden="true"></i> Khách hàng</h3>
          <div class="mk-khach">
            <span class="mk-khach-icon" aria-hidden="true"><i class="bi bi-person-circle"></i></span>
            <div class="mk-khach-tt">
              <div class="mk-khach-ten">{{ du.tenKhach || 'Khách lẻ' }}</div>
              <div v-if="du.sdtKhach" class="mk-khach-sdt">{{ du.sdtKhach }}</div>
            </div>
          </div>
        </section>

        <!-- Thẻ Thông tin đơn hàng (chỉ đọc, ẩn công tắc giao hàng, nút đổi phiếu, ô nhập tiền, nút thanh toán) -->
        <section class="ad-card mk-khoi" aria-labelledby="mk-tt">
          <div class="mk-tieu-de-hang">
            <h3 id="mk-tt" class="mk-tieu-de m-0"><i class="bi bi-receipt-cutoff" aria-hidden="true"></i> Thông tin đơn hàng</h3>
            <span class="mk-loai-don" :class="{ 'is-giao': du.giaoHang }">
              <i :class="du.giaoHang ? 'bi bi-truck' : 'bi bi-shop'" aria-hidden="true"></i>
              {{ du.giaoHang ? 'Giao hàng' : 'Tại quầy' }}
            </span>
          </div>

          <!-- Phiếu giảm giá (giống .bh-phieu-ap nhưng không có nút đổi phiếu) -->
          <div v-if="du.phieu" class="mk-phieu" data-testid="mk-phieu">
            <i class="bi bi-ticket-perforated" aria-hidden="true"></i>
            <span>
              Đang áp dụng phiếu <b>{{ du.phieu.ma }}</b> <span class="mk-lien">(giảm <b>{{ formatMoney(du.phieu.giam) }}</b>)</span>
              <small v-if="du.phieu.thongTin" class="mk-phieu-tt"><template v-for="(t, i) in cumThongTin(du.phieu.thongTin)" :key="i">{{ i ? ' · ' : '' }}<span class="mk-lien">{{ t }}</span></template></small>
            </span>
          </div>

          <!-- Các dòng tiền giống khối Thông tin đơn hàng ở quầy -->
          <dl class="mk-dong-tien">
            <div v-for="d in dongTien" :key="d.khoa">
              <dt>{{ d.nhan }}</dt>
              <dd :class="{ 'mk-giam': d.dau === '-' && d.so, 'mk-free': d.khoa === 'phi-van-chuyen' && d.so === 0 }">{{ chuTien(d) }}</dd>
            </div>
          </dl>

          <div class="mk-phai-tra">
            <span>Tổng thanh toán</span>
            <strong data-testid="mk-tong">{{ formatMoney(du.tongThanhToan) }}</strong>
          </div>

          <div v-if="du.phuongThuc" class="mk-pt" data-testid="mk-phuong-thuc">
            <span>Hình thức thanh toán</span>
            <b>{{ du.phuongThuc }}</b>
          </div>

          <!-- Mã QR chuyển khoản (chỉ hiện khi khách thanh toán chuyển khoản / kết hợp) -->
          <div v-if="du.qr?.anh" class="mk-qr">
            <img :src="du.qr.anh" :alt="`Mã QR chuyển khoản ${formatMoney(du.qr.soTien)}`" class="mk-qr-anh" />
            <p class="mk-qr-tieu-de">Quét mã để chuyển khoản</p>
            <dl class="mk-qr-tt">
              <div v-if="du.qr.nganHang"><dt>Ngân hàng</dt><dd>{{ du.qr.nganHang }}</dd></div>
              <div v-if="du.qr.soTaiKhoan"><dt>Số tài khoản</dt><dd class="mk-qr-stk">{{ du.qr.soTaiKhoan }}</dd></div>
              <div v-if="du.qr.chuTaiKhoan"><dt>Chủ tài khoản</dt><dd>{{ du.qr.chuTaiKhoan }}</dd></div>
              <div><dt>Số tiền</dt><dd class="mk-qr-tien">{{ formatMoney(du.qr.soTien) }}</dd></div>
              <div v-if="du.qr.noiDung"><dt>Nội dung</dt><dd class="fw-bold">{{ du.qr.noiDung }}</dd></div>
            </dl>
            <div v-if="du.qr.daNhan" class="mk-ck-da-nhan">
              <i class="bi bi-check-circle-fill" aria-hidden="true"></i>
              Đã nhận tiền<template v-if="du.qr.maGiaoDich"> · {{ du.qr.maGiaoDich }}</template>
            </div>
          </div>
        </section>
      </aside>
    </main>

    <!-- Trạng thái chờ khi chưa có sản phẩm -->
    <main v-else class="mk-trong">
      <div class="ad-card mk-trong-the">
        <span class="ad-icon-box mk-trong-icon" aria-hidden="true"><i class="bi bi-shop"></i></span>
        <div class="mk-chao">Xin chào quý khách!</div>
        <div class="mk-chao-phu">
          {{ du?.maHoaDon ? 'Nhân viên đang thêm sản phẩm vào hóa đơn ' + du.maHoaDon + '…' : 'Sản phẩm và thông tin đơn hàng sẽ hiển thị tại đây khi nhân viên lên đơn.' }}
        </div>
      </div>
    </main>
  </div>
</template>

<style scoped>
/* Đồng bộ màu nền, thẻ .ad-card, bảng .ad-table và bố cục 2 cột giống BanHangPage.vue */
.mk {
  position: fixed;
  inset: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  background: #f3f6fb;
  color: var(--fs-text, #18242f);
  font-family: system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif;
}
.mk-dau {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.75rem 1.75rem;
  background: #fff;
  border-bottom: 1px solid var(--fs-line, #e6eaf0);
}
.mk-dau-trai {
  display: flex;
  align-items: center;
  gap: 0.9rem;
}
.mk-logo {
  height: 40px;
  width: auto;
}
.mk-dau-chu {
  display: flex;
  flex-direction: column;
  padding-left: 0.9rem;
  border-left: 1px solid var(--fs-line, #e6eaf0);
}
.mk-dau-tieu-de {
  font-size: 1.05rem;
  font-weight: 700;
  line-height: 1.2;
}
.mk-dau-phu {
  font-size: 0.8rem;
  color: var(--fs-muted, #7b8794);
}
.mk-ma {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  padding: 0.4rem 0.95rem;
  border-radius: 999px;
  background: var(--fs-primary-soft, #e7f1fd);
  color: var(--fs-primary-dark, #075fc0);
  font-size: 0.95rem;
}

/* Bố cục 2 cột giống .bh-luoi ở BanHangPage.vue */
.mk-luoi {
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(340px, 1fr);
  gap: 1rem;
  padding: 1.25rem 1.75rem 1.75rem;
  align-items: start;
}
.mk-trai,
.mk-phai {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  min-width: 0;
}
.mk-card {
  padding: 1.15rem 1.25rem;
}
.mk-khoi {
  padding: 1.1rem 1.25rem;
}
.mk-gio-dau {
  margin-bottom: 0.85rem;
}
.mk-tieu-de-hang {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}
.mk-tieu-de {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.98rem;
  font-weight: 700;
  margin: 0 0 0.75rem;
  color: var(--fs-text, #18242f);
}
.mk-tieu-de > .bi {
  color: var(--fs-primary, #0977ec);
}

/* Bảng giỏ hàng giống .bh-gio */
.mk-cot-anh {
  width: 68px;
}
.mk-cot-ten {
  min-width: 170px;
}
.mk-dong-anh {
  position: relative;
  display: inline-grid;
  place-items: center;
  width: 52px;
  height: 52px;
  border-radius: 10px;
  background: #fff;
  border: 1px solid var(--fs-line, #e6eaf0);
  overflow: hidden;
  padding: 3px;
  color: var(--fs-muted, #7b8794);
}
.mk-dong-anh img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}
.mk-giam-anh {
  position: absolute;
  top: 2px;
  right: 2px;
  padding: 1px 4px;
  border-radius: 6px;
  background: var(--fs-danger, #dc3545);
  color: #fff;
  font-size: 0.65rem;
  font-weight: 700;
  line-height: 1.2;
}
.mk-sl-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 30px;
  padding: 0.15rem 0.55rem;
  border-radius: 8px;
  background: var(--fs-surface, #f7f9fc);
  border: 1px solid var(--fs-line, #e6eaf0);
  font-weight: 700;
  font-size: 0.92rem;
}
.mk-sl-chi-tiet {
  font-size: 0.75rem;
  margin-top: 2px;
}
.mk-thanh-tien {
  color: var(--fs-text, #18242f);
}

/* Khách hàng & Giao hàng (chỉ đọc) */
.mk-khach {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 0.6rem 0.8rem;
  border-radius: 12px;
  background: var(--fs-surface, #f7f9fc);
  border: 1px solid var(--fs-line-soft, #eef1f5);
}
.mk-khach-icon {
  font-size: 1.65rem;
  line-height: 1;
  color: var(--fs-primary, #0977ec);
}
.mk-khach-ten {
  font-weight: 700;
  font-size: 0.98rem;
}
.mk-khach-sdt {
  font-size: 0.84rem;
  color: var(--fs-muted, #7b8794);
}
.mk-thong-tin-nho {
  margin: 0;
  display: grid;
  gap: 0.45rem;
}
.mk-thong-tin-nho div {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  font-size: 0.9rem;
}
.mk-thong-tin-nho dt {
  color: var(--fs-muted, #7b8794);
  font-weight: 500;
  flex: none;
}
.mk-thong-tin-nho dd {
  margin: 0;
  font-weight: 600;
  text-align: right;
}

/* Nhãn loại đơn (Tại quầy / Giao hàng) */
.mk-loai-don {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.25rem 0.65rem;
  border-radius: 999px;
  background: var(--fs-surface, #f7f9fc);
  color: #475569;
  font-size: 0.8rem;
  font-weight: 600;
}
.mk-loai-don.is-giao {
  background: var(--fs-primary-soft, #e7f1fd);
  color: var(--fs-primary-dark, #075fc0);
}

/* Phiếu giảm giá giống .bh-phieu-ap */
.mk-phieu {
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  padding: 0.6rem 0.75rem;
  margin-bottom: 0.65rem;
  border-radius: 10px;
  background: #ecfdf5;
  font-size: 0.9rem;
  line-height: 1.45;
}
.mk-phieu > .bi {
  color: #16a34a;
  font-size: 1.05rem;
  line-height: 1.3;
}
.mk-phieu b {
  color: #15803d;
}
.mk-phieu-tt {
  display: block;
  margin-top: 4px;
  padding-top: 4px;
  border-top: 1px dashed #bbf7d0;
  font-size: 0.82rem;
  color: #475569;
}
.mk-lien {
  white-space: nowrap;
}

/* Hóa đơn hoàn tất sau thanh toán: full-width 2 cột giống .mk-luoi để tận dụng toàn bộ màn hình khách */
.mk-hoan-tat {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 1rem;
  padding: 1.25rem 1.75rem 1.75rem;
}
.mk-bl-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
  padding: 1.15rem 1.5rem;
  background: linear-gradient(135deg, #f0fdf4 0%, #ffffff 65%);
  border: 1px solid #bbf7d0;
}
.mk-bl-dau-trai {
  display: flex;
  align-items: center;
  gap: 1rem;
}
.mk-bl-icon {
  display: inline-grid;
  place-items: center;
  width: 54px;
  height: 54px;
  border-radius: 16px;
  background: #dcfce7;
  font-size: 2rem;
  color: #16a34a;
  line-height: 1;
  flex: none;
}
.mk-bl-tieu-de-hang {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-wrap: wrap;
}
.mk-bl-tieu-de {
  margin: 0;
  font-size: 1.45rem;
  font-weight: 800;
  color: #15803d;
}
.mk-bl-badge-ok {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  padding: 0.22rem 0.65rem;
  border-radius: 999px;
  background: #16a34a;
  color: #fff;
  font-size: 0.78rem;
  font-weight: 700;
}
.mk-bl-phu {
  margin: 0.2rem 0 0;
  font-size: 0.94rem;
  color: #475569;
}
.mk-bl-nut-cho {
  white-space: nowrap;
}
.mk-bl-luoi {
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(380px, 1fr);
  gap: 1rem;
  align-items: stretch;
}
.mk-bl-trai,
.mk-bl-phai {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  min-width: 0;
}
.mk-bl-sp-card {
  flex: 1;
  display: flex;
  flex-direction: column;
}
.mk-bl-bang {
  flex: 1;
}
.mk-bl-meta {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.75rem 1.25rem;
  padding: 0.9rem 1.1rem;
  border-radius: 12px;
  background: var(--fs-surface, #f8fafc);
  border: 1px solid var(--fs-line-soft, #eef1f5);
  font-size: 0.92rem;
}
.mk-bl-meta div {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}
.mk-bl-meta span {
  color: var(--fs-muted, #64748b);
  font-size: 0.78rem;
}
.mk-bl-giao {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  margin-top: 0.85rem;
  padding: 0.7rem 0.95rem;
  border-radius: 10px;
  background: #eff6ff;
  border: 1px solid #dbeafe;
  color: #1e3a8a;
  font-size: 0.9rem;
}
.mk-bl-cam-on {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  margin-top: 1rem;
  padding: 0.75rem 1rem;
  border-radius: 10px;
  background: #f8fafc;
  border: 1px dashed var(--fs-line, #cbd5e1);
  color: #475569;
  font-size: 0.88rem;
}
.mk-bl-cam-on .bi {
  color: var(--fs-primary, #0977ec);
  font-size: 1.1rem;
  flex: none;
}
.mk-bl-tt-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}
.mk-bl-pill-paid {
  padding: 0.22rem 0.7rem;
  border-radius: 999px;
  background: #dcfce7;
  color: #15803d;
  font-size: 0.78rem;
  font-weight: 700;
}
.mk-bl-phai-tra {
  padding: 0.95rem 0 0.35rem;
}
.mk-bl-phai-tra strong {
  font-size: 1.9rem;
}
.mk-bl-chi-tiet-tt {
  margin: 0.6rem 0 0;
  padding: 0.75rem 0.9rem;
  border-radius: 10px;
  background: var(--fs-surface, #f8fafc);
  border: 1px solid var(--fs-line-soft, #eef1f5);
  font-size: 0.92rem;
}
.mk-bl-chi-tiet-tt:empty {
  display: none;
}
.mk-bl-chi-tiet-tt div {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.28rem 0;
}
.mk-bl-chi-tiet-tt dt {
  color: #64748b;
  font-weight: 500;
}
.mk-bl-chi-tiet-tt dd {
  margin: 0;
  font-weight: 600;
  text-align: right;
}
.mk-bl-thua dt,
.mk-bl-thua dd {
  color: #15803d;
  font-weight: 700;
}
.mk-bl-qr-box {
  margin-top: auto;
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.95rem 1rem;
  border-radius: 12px;
  border: 1px solid var(--fs-line, #e6eaf0);
  background: #f8fafc;
}
.mk-bl-qr-img {
  width: 124px;
  height: 124px;
  border-radius: 10px;
  background: #fff;
  padding: 6px;
  border: 1px solid var(--fs-line, #e6eaf0);
  flex: none;
}
.mk-bl-qr-chu {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  min-width: 0;
}
.mk-bl-qr-nhan {
  font-size: 0.8rem;
  font-weight: 600;
  color: #64748b;
  text-transform: uppercase;
  letter-spacing: 0.02em;
}
.mk-bl-qr-ma {
  font-size: 1.15rem;
  color: var(--fs-primary-dark, #075fc0);
}
.mk-bl-qr-chu small {
  font-size: 0.82rem;
  color: #475569;
  line-height: 1.4;
}

/* Các dòng tiền & tổng thanh toán giống .bh-tong */
.mk-dong-tien {
  margin: 0;
}
.mk-dong-tien div {
  display: flex;
  justify-content: space-between;
  padding: 0.38rem 0;
  font-size: 0.95rem;
}
.mk-dong-tien dt {
  font-weight: 500;
  color: #475569;
}
.mk-dong-tien dd {
  margin: 0;
  font-weight: 600;
}
.mk-dong-tien dd.mk-giam,
.mk-dong-tien dd.mk-free {
  color: var(--fs-success, #198754);
}
.mk-phai-tra {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 0.4rem;
  padding-top: 0.8rem;
  border-top: 1px dashed var(--fs-line, #e6eaf0);
  font-size: 1.02rem;
  font-weight: 700;
}
.mk-phai-tra strong {
  font-size: 1.65rem;
  color: var(--fs-danger, #dc3545);
}
.mk-pt {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 0.75rem;
  padding: 0.55rem 0.8rem;
  border-radius: 10px;
  background: var(--fs-surface, #f7f9fc);
  font-size: 0.88rem;
  color: #475569;
}
.mk-pt b {
  color: var(--fs-text, #18242f);
}

/* QR chuyển khoản */
.mk-qr {
  margin-top: 0.85rem;
  padding: 0.9rem;
  border-radius: 12px;
  background: #f8fafc;
  border: 1px solid var(--fs-line, #e6eaf0);
  text-align: center;
}
.mk-qr-anh {
  width: 190px;
  height: 190px;
  border-radius: 10px;
  background: #fff;
  padding: 6px;
  border: 1px solid var(--fs-line, #e6eaf0);
}
.mk-qr-tieu-de {
  margin: 0.5rem 0 0.45rem;
  font-weight: 700;
  font-size: 0.9rem;
  color: var(--fs-primary-dark, #075fc0);
}
.mk-qr-tt {
  margin: 0;
  text-align: left;
  font-size: 0.84rem;
}
.mk-qr-tt div {
  display: flex;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.2rem 0;
}
.mk-qr-tt dt {
  color: var(--fs-muted, #7b8794);
  font-weight: 500;
}
.mk-qr-tt dd {
  margin: 0;
  font-weight: 600;
  text-align: right;
}
.mk-qr-stk {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
.mk-qr-tien {
  color: var(--fs-danger, #dc3545);
  font-weight: 700;
}
.mk-ck-da-nhan {
  margin-top: 0.6rem;
  padding: 0.45rem 0.7rem;
  border-radius: 8px;
  background: #ecfdf5;
  color: #15803d;
  font-size: 0.85rem;
  font-weight: 600;
}

/* Trạng thái chờ */
.mk-trong {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 2rem;
}
.mk-trong-the {
  max-width: 520px;
  width: 100%;
  padding: 2.25rem 2rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.6rem;
  text-align: center;
}
.mk-trong-icon {
  width: 56px;
  height: 56px;
  font-size: 1.6rem;
  border-radius: 16px;
}
.mk-chao {
  font-size: 1.75rem;
  font-weight: 800;
  color: var(--fs-primary-dark, #075fc0);
}
.mk-chao-phu {
  font-size: 0.98rem;
  color: var(--fs-muted, #7b8794);
}

@media (max-width: 960px) {
  .mk-luoi,
  .mk-bl-luoi {
    grid-template-columns: 1fr;
  }
  .mk-luoi,
  .mk-hoan-tat {
    padding: 1rem;
  }
  .mk-bl-meta {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
