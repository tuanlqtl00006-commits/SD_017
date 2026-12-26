<script setup>
// Chi nhánh của hóa đơn (chỉ hiện khi cửa hàng có từ hai chi nhánh). Đơn online còn Chờ xác nhận thì chọn được nơi giao.
import { ref } from 'vue'
import api from '../../services/api'
import { useToast } from '../../composables/useToast'

const props = defineProps({ idHoaDon: { type: [Number, String], required: true }, cn: { type: Object, required: true } })
const emit = defineEmits(['doi'])
const toast = useToast()
const dangLuu = ref(false)

async function chon(e) {
  const v = e.target.value
  dangLuu.value = true
  try {
    emit('doi', (await api.put(`/hoa-don/${props.idHoaDon}/chi-nhanh`, { idChiNhanh: v ? Number(v) : null })).data)
    toast.success(v ? 'Đã chọn chi nhánh giao đơn.' : 'Hệ thống sẽ tự chọn chi nhánh khi xác nhận đơn.')
  } catch (err) {
    e.target.value = props.cn.daChon ? props.cn.id : ''
    toast.error(err.message || 'Không đổi được chi nhánh.')
  } finally {
    dangLuu.value = false
  }
}
</script>

<template>
  <section class="ad-card d-flex flex-wrap align-items-center gap-3 py-3" data-testid="hd-chi-nhanh">
    <label class="fw-semibold mb-0" for="hd-chon-chi-nhanh"><i class="bi bi-shop me-1" aria-hidden="true"></i> {{ cn.duocDoi ? 'Giao từ chi nhánh' : 'Chi nhánh' }}</label>
    <template v-if="cn.duocDoi">
      <select id="hd-chon-chi-nhanh" class="form-select ad-control w-auto" :value="cn.daChon ? cn.id : ''" :disabled="dangLuu" @change="chon">
        <option value="">Tự chọn nơi đủ hàng</option>
        <option v-for="c in cn.luaChon" :key="c.id" :value="c.id">{{ c.ten }} ({{ c.du ? 'đủ hàng' : 'không đủ hàng' }})</option>
      </select>
      <small v-if="!cn.luaChon.some((c) => c.du)" class="text-danger">Chưa chi nhánh nào đủ cả đơn. Chuyển hàng về một chi nhánh rồi xác nhận.</small>
    </template>
    <span v-else>{{ cn.ten }}</span>
  </section>
</template>
