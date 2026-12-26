<script setup>
// Thanh nổi ở cuối màn hình khi khách đang chọn sản phẩm để so sánh.
import { useSanPhamLuu } from '../../composables/useSanPhamLuu'

const { luu, doiSoSanh, xoaSoSanh } = useSanPhamLuu()
</script>

<template>
  <div v-if="luu.soSanh.length" class="tss" role="region" aria-label="Sản phẩm đang chọn để so sánh" data-testid="thanh-so-sanh">
    <ul class="tss-ds">
      <li v-for="x in luu.soSanh" :key="x.id" :title="x.ten">
        <img v-if="x.anh" :src="x.anh" :alt="x.ten" />
        <i v-else class="bi bi-image" aria-hidden="true"></i>
        <button type="button" :aria-label="`Bỏ ${x.ten} khỏi so sánh`" @click="doiSoSanh(x)"><i class="bi bi-x" aria-hidden="true"></i></button>
      </li>
    </ul>
    <RouterLink v-if="luu.soSanh.length > 1" to="/shop/so-sanh" class="btn btn-primary btn-sm rounded-pill px-3 fw-semibold">So sánh ({{ luu.soSanh.length }})</RouterLink>
    <span v-else class="tss-nhac">Chọn thêm 1 sản phẩm</span>
    <button type="button" class="btn btn-link btn-sm p-0 text-secondary tss-xoa" @click="xoaSoSanh">Xóa hết</button>
  </div>
</template>

<style scoped>
.tss {
  position: fixed;
  left: 24px;
  bottom: 18px;
  z-index: 1030;
  display: flex;
  align-items: center;
  gap: 14px;
  max-width: calc(100vw - 110px);
  padding: 10px 16px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 999px;
  box-shadow: 0 10px 34px rgba(15, 23, 42, 0.18);
}
.tss-ds {
  display: flex;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.tss-ds li {
  position: relative;
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  background: #f3f4f6;
  border-radius: 10px;
}
.tss-ds img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  mix-blend-mode: multiply;
}
.tss-ds button {
  position: absolute;
  top: -7px;
  right: -7px;
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  padding: 0;
  color: #fff;
  background: #475569;
  border: 0;
  border-radius: 999px;
}
.tss .btn,
.tss-nhac {
  white-space: nowrap;
}
.tss-nhac {
  font-size: 0.86rem;
  color: #64748b;
}
@media (max-width: 575px) {
  .tss {
    left: 12px;
    max-width: calc(100vw - 96px);
    gap: 10px;
    padding: 8px 12px;
    border-radius: 18px;
  }
  /* đủ chỗ cho nút So sánh: từng ảnh đã có dấu X để bỏ */
  .tss-xoa {
    display: none;
  }
  .tss-ds li {
    width: 34px;
    height: 34px;
  }
}
</style>
