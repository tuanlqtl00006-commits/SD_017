<script setup>
// Sản phẩm yêu thích (khách đăng nhập: lưu theo tài khoản) và đã xem gần đây (lưu trên trình duyệt), xem useSanPhamLuu. Giá, tên, ảnh luôn lấy mới từ cửa hàng.
import { computed, onMounted, ref } from 'vue'
import { cuaHangService } from '../../services/cuaHangService'
import { datBaoMail, useSanPhamLuu } from '../../composables/useSanPhamLuu'
import { useToast } from '../../composables/useToast'
import { layPhien } from '../../services/phien'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { formatMoney } from '../../utils/format'
import TheSanPham from '../../components/shop/TheSanPham.vue'

const { luu, taiKhoan, doiYeuThich, doiSoVoiLucLuu } = useSanPhamLuu()
const toast = useToast()
const daDangNhap = computed(() => taiKhoan.daDongBo || !!layPhien('khach')?.nguoiDung?.id)
const dangDatMail = ref(false)
async function doiBaoMail(e) {
  const o = e.target
  dangDatMail.value = true
  try {
    await datBaoMail(o.checked)
    toast.success(taiKhoan.baoMail ? 'Cửa hàng sẽ gửi email khi món yêu thích giảm giá hoặc có hàng lại.' : 'Đã tắt email về món yêu thích.')
  } catch (err) {
    toast.error(err.message || 'Chưa đổi được, bạn thử lại.')
  } finally {
    o.checked = taiKhoan.baoMail
    dangDatMail.value = false
  }
}
const dangTai = ref(true)
const tatCa = ref([])

async function tai() {
  tatCa.value = (await cuaHangService.getDanhSachSanPham()) || []
}
onMounted(async () => {
  try {
    await tai()
  } finally {
    dangTai.value = false
  }
})
useAutoRefresh(tai, 3000, { chuKyMs: 60_000, chuDe: ['san-pham', 'ton-kho', 'giam-gia'] })

const theoId = computed(() => new Map(tatCa.value.map((s) => [s.id, s])))
const yeuThich = computed(() => luu.yeuThich.map((id) => theoId.value.get(id)).filter(Boolean))
function nhan(sp) {
  const d = doiSoVoiLucLuu(sp)
  if (d.het) return 'Đang hết hàng'
  return [d.coLai && 'Có hàng lại', d.giam && `Giảm ${formatMoney(d.giam)} so với lúc lưu`, d.tang && `Tăng ${formatMoney(d.tang)} so với lúc lưu`].filter(Boolean).join(' · ')
}
const tinVui = computed(() => {
  const ds = yeuThich.value.map(doiSoVoiLucLuu).filter((d) => !d.het)
  const giam = ds.filter((d) => d.giam).length
  const coLai = ds.filter((d) => d.coLai).length
  return [giam && `${giam} sản phẩm đang rẻ hơn lúc bạn lưu`, coLai && `${coLai} sản phẩm có hàng lại`].filter(Boolean).join(', ')
})
// Tải được danh sách rồi mà không thấy: cửa hàng đã ngừng bán
const ngungBan = computed(() => (tatCa.value.length ? luu.yeuThich.filter((id) => !theoId.value.has(id)) : []))
const daXem = computed(() => luu.daXem.filter((id) => !luu.yeuThich.includes(id)).map((id) => theoId.value.get(id)).filter(Boolean).slice(0, 8))
</script>

<template>
  <div class="py-4">
    <div class="vnb-container">
      <nav aria-label="breadcrumb" class="mb-3">
        <ol class="breadcrumb mb-0 small">
          <li class="breadcrumb-item"><RouterLink to="/shop">Trang chủ</RouterLink></li>
          <li class="breadcrumb-item active" aria-current="page">Yêu thích</li>
        </ol>
      </nav>

      <h1 class="yt-tieu-de">Sản phẩm yêu thích</h1>
      <p v-if="!daDangNhap" class="text-secondary small mb-3" data-testid="yt-chua-dang-nhap">
        Danh sách đang lưu trên trình duyệt này. <RouterLink to="/shop/dang-nhap">Đăng nhập</RouterLink> để xem được trên mọi máy và nhận tin khi giảm giá.
      </p>
      <p v-else-if="!taiKhoan.daDongBo" class="text-secondary small mb-3">Chưa nối được máy chủ, đang hiện danh sách lưu trên trình duyệt này.</p>
      <div v-else class="small mb-3">
        <p class="text-secondary mb-1">Danh sách lưu theo tài khoản, đăng nhập máy nào cũng thấy.</p>
        <div v-if="taiKhoan.coEmail" class="form-check form-switch">
          <input id="yt-bao-mail" class="form-check-input" type="checkbox" role="switch" :checked="taiKhoan.baoMail" :disabled="dangDatMail" data-testid="yt-bao-mail" @change="doiBaoMail" />
          <label class="form-check-label" for="yt-bao-mail">Gửi email cho tôi khi món yêu thích giảm giá hoặc có hàng lại</label>
        </div>
        <p v-else class="text-secondary mb-0">Thêm email ở trang <RouterLink to="/shop/tai-khoan">Tài khoản</RouterLink> để nhận tin khi giảm giá hoặc có hàng lại.</p>
      </div>

      <div v-if="dangTai" class="yt-trong">Đang tải sản phẩm…</div>
      <template v-else>
        <p v-if="ngungBan.length" class="alert alert-warning py-2 small" data-testid="yt-ngung-ban">
          {{ ngungBan.length }} sản phẩm bạn từng yêu thích hiện không còn bán.
          <button type="button" class="btn btn-link btn-sm p-0 align-baseline" @click="ngungBan.forEach(doiYeuThich)">Bỏ khỏi danh sách</button>
        </p>
        <p v-if="tinVui" class="alert alert-success py-2 small" data-testid="yt-tin-vui">{{ tinVui }}.</p>
        <div v-if="!yeuThich.length" class="yt-trong" data-testid="yt-trong">
          <i class="bi bi-heart fs-2 d-block mb-2" aria-hidden="true"></i>
          <p class="mb-3">Bạn chưa yêu thích sản phẩm nào. Bấm hình trái tim trên sản phẩm để lưu lại.</p>
          <RouterLink to="/shop/san-pham" class="btn btn-primary rounded-pill px-4">Xem sản phẩm</RouterLink>
        </div>
        <div v-else class="yt-luoi" data-testid="yt-ds"><TheSanPham v-for="sp in yeuThich" :key="sp.id" :sp="sp" :nhan="nhan(sp)" /></div>

        <section v-if="daXem.length" class="mt-5" data-testid="yt-da-xem">
          <h2 class="yt-tieu-de is-nho">Đã xem gần đây</h2>
          <div class="yt-luoi"><TheSanPham v-for="sp in daXem" :key="sp.id" :sp="sp" /></div>
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped>
.yt-tieu-de {
  margin: 0 0 4px;
  font-size: 1.7rem;
  font-weight: 800;
  letter-spacing: -0.02em;
}
.yt-tieu-de.is-nho {
  margin-bottom: 16px;
  font-size: 1.35rem;
}
.yt-trong {
  padding: 48px 20px;
  text-align: center;
  color: #64748b;
  background: #fff;
  border: 1px solid #eef0f4;
  border-radius: 20px;
}
.yt-luoi {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}
@media (max-width: 991px) {
  .yt-luoi {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 767px) {
  .yt-luoi {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
  }
}
</style>
