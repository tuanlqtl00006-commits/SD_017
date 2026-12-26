<script setup>
// Lập phiếu chuyển hàng: chọn nơi gửi, nơi nhận, thêm sản phẩm (hiện số còn ở nơi gửi). Lập xong hàng rời kho gửi ngay.
import { computed, onMounted, reactive, ref } from 'vue'
import api from '../../services/api'
import BaseModal from '../common/BaseModal.vue'
import { useToast } from '../../composables/useToast'
import { hoiXacNhan } from '../../composables/useXacNhan'
import { includesText } from '../../utils/text'

const emit = defineEmits(['close', 'xong'])
const toast = useToast()
const kho = ref({ chiNhanh: [], ds: [] })
const f = reactive({ idGui: '', idNhan: '', ghiChu: '', items: [] })
const tim = ref('')
const loi = ref('')
const dangGui = ref(false)

onMounted(async () => {
  try {
    kho.value = (await api.get('/chi-nhanh/ton-kho')).data
    f.idGui = kho.value.chiNhanh[0]?.id ?? ''
    f.idNhan = kho.value.chiNhanh.length === 2 ? kho.value.chiNhanh[1].id : ''
  } catch (e) {
    loi.value = e.message || 'Không tải được tồn kho.'
  }
})
const con = (s) => s.ton[f.idGui] || 0
const theoId = computed(() => new Map(kho.value.ds.map((s) => [s.id, s])))
const goiY = computed(() => {
  if (!tim.value.trim()) return []
  const daCo = new Set(f.items.map((x) => x.id))
  return kho.value.ds.filter((s) => con(s) > 0 && !daCo.has(s.id) && includesText(`${s.ma} ${s.tenSanPham} ${s.phanLoai}`, tim.value)).slice(0, 8)
})
function them(s) {
  f.items.push({ id: s.id, soLuong: 1 })
  tim.value = ''
}
function doiGui() {
  if (f.idNhan === f.idGui) f.idNhan = ''
}
const loiDong = (x) => {
  const n = Number(x.soLuong)
  if (!Number.isInteger(n) || n < 1) return 'Nhập số từ 1.'
  const c = con(theoId.value.get(x.id))
  return n > c ? `Chỉ còn ${c}.` : ''
}
async function gui() {
  if (dangGui.value) return
  loi.value = ''
  if (!f.idGui || !f.idNhan) loi.value = 'Chọn chi nhánh gửi và chi nhánh nhận.'
  else if (!f.items.length) loi.value = 'Phiếu chưa có sản phẩm nào.'
  else if (f.items.some(loiDong)) loi.value = 'Có sản phẩm nhập sai số lượng.'
  if (loi.value) return
  const ten = (id) => kho.value.chiNhanh.find((c) => c.id === id)?.ten
  const tong = f.items.reduce((s, x) => s + Number(x.soLuong), 0)
  if (!(await hoiXacNhan({ title: 'Lập phiếu chuyển hàng', message: `Chuyển ${tong} sản phẩm từ ${ten(f.idGui)} sang ${ten(f.idNhan)}? Hàng rời kho ${ten(f.idGui)} ngay.` }))) return
  dangGui.value = true
  try {
    const { data } = await api.post('/chuyen-hang', { idGui: f.idGui, idNhan: f.idNhan, ghiChu: f.ghiChu, items: f.items.map((x) => ({ idBienThe: x.id, soLuong: Number(x.soLuong) })) })
    toast.success(`Đã lập phiếu ${data[0].ma}.`)
    emit('xong', data)
  } catch (e) {
    loi.value = e.message || 'Không lập được phiếu.'
  } finally {
    dangGui.value = false
  }
}
</script>

<template>
  <BaseModal title="Lập phiếu chuyển hàng" size="lg" static-backdrop @close="emit('close')">
    <div class="row g-3">
      <div class="col-md-6">
        <label class="ad-label" for="ch-gui">Từ chi nhánh</label>
        <select id="ch-gui" v-model="f.idGui" class="form-select ad-control" @change="doiGui"><option v-for="c in kho.chiNhanh" :key="c.id" :value="c.id">{{ c.ten }}</option></select>
      </div>
      <div class="col-md-6">
        <label class="ad-label" for="ch-nhan">Sang chi nhánh</label>
        <select id="ch-nhan" v-model="f.idNhan" class="form-select ad-control">
          <option value="" disabled>Chọn chi nhánh nhận</option>
          <option v-for="c in kho.chiNhanh.filter((x) => x.id !== f.idGui)" :key="c.id" :value="c.id">{{ c.ten }}</option>
        </select>
      </div>
      <div class="col-12">
        <label class="ad-label" for="ch-tim">Thêm sản phẩm</label>
        <input id="ch-tim" v-model="tim" type="text" class="form-control ad-control" placeholder="Gõ mã hoặc tên sản phẩm" autocomplete="off" />
        <div v-if="goiY.length" class="list-group mt-1" data-testid="ch-goi-y">
          <button v-for="s in goiY" :key="s.id" type="button" class="list-group-item list-group-item-action d-flex justify-content-between" @click="them(s)">
            <span>{{ s.tenSanPham }} <small class="text-muted">{{ s.ma }} · {{ s.phanLoai }}</small></span><span class="text-nowrap">còn {{ con(s) }}</span>
          </button>
        </div>
        <p v-else-if="tim.trim()" class="ad-hint mt-1 mb-0">Không có sản phẩm nào còn hàng ở chi nhánh gửi khớp "{{ tim }}".</p>
      </div>
    </div>
    <table v-if="f.items.length" class="ad-table mt-3" data-testid="ch-dong">
      <thead><tr><th>Sản phẩm</th><th class="text-center">Còn ở nơi gửi</th><th style="width: 130px">Số chuyển</th><th></th></tr></thead>
      <tbody>
        <tr v-for="(x, i) in f.items" :key="x.id">
          <td class="ad-cell-wrap">{{ theoId.get(x.id).tenSanPham }} <small class="text-muted d-block">{{ theoId.get(x.id).ma }} · {{ theoId.get(x.id).phanLoai }}</small></td>
          <td class="text-center">{{ con(theoId.get(x.id)) }}</td>
          <td>
            <input v-model="x.soLuong" type="number" min="1" class="form-control ad-control" :class="{ 'is-invalid': loiDong(x) }" :aria-label="`Số lượng ${theoId.get(x.id).ma}`" />
            <small v-if="loiDong(x)" class="text-danger">{{ loiDong(x) }}</small>
          </td>
          <td><button type="button" class="ad-icon-btn" :aria-label="`Bỏ ${theoId.get(x.id).ma}`" @click="f.items.splice(i, 1)"><i class="bi bi-x-lg" aria-hidden="true"></i></button></td>
        </tr>
      </tbody>
    </table>
    <div class="mt-3">
      <label class="ad-label" for="ch-ghi-chu">Ghi chú</label>
      <input id="ch-ghi-chu" v-model="f.ghiChu" type="text" class="form-control ad-control" maxlength="255" />
    </div>
    <p v-if="loi" class="text-danger mt-3 mb-0" role="alert">{{ loi }}</p>
    <template #footer>
      <button type="button" class="ad-btn" @click="emit('close')">Hủy</button>
      <button type="button" class="ad-btn ad-btn-primary" data-testid="ch-gui-phieu" :disabled="dangGui" @click="gui">Lập phiếu</button>
    </template>
  </BaseModal>
</template>
