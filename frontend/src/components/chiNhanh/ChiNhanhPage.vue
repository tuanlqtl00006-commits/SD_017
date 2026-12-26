<script setup>
// Danh sách chi nhánh (chỉ Quản lý): thêm / sửa / ngừng chi nhánh và xếp nhân viên về từng chi nhánh.
import { computed, onMounted, reactive, ref } from 'vue'
import api from '../../services/api'
import BaseModal from '../common/BaseModal.vue'
import { useLoiForm } from '../../composables/useLoiForm'
import { useToast } from '../../composables/useToast'
import { useAutoRefresh } from '../../composables/useAutoRefresh'
import { hoiXacNhan } from '../../composables/useXacNhan'
import { taiChiNhanh } from '../../composables/useChiNhanh'

const toast = useToast()
const ds = ref([])
const nhanVien = ref([])
const dangTai = ref(true)
const loiTai = ref('')
const dangLuu = ref(false)

async function tai() {
  try {
    const [a, b] = await Promise.all([api.get('/chi-nhanh'), api.get('/chi-nhanh/nhan-vien')])
    ds.value = a.data
    nhanVien.value = b.data
    loiTai.value = ''
  } catch (e) {
    loiTai.value = e.message || 'Không tải được danh sách chi nhánh.'
  } finally {
    dangTai.value = false
  }
}
onMounted(tai)
useAutoRefresh(tai, 3000, { chuDe: ['nhan-vien', 'ton-kho', 'hoa-don'] })

const dangMo = computed(() => ds.value.filter((c) => c.hoatDong))

/* ----- Thêm / sửa ----- */
const moForm = ref(false)
const form = reactive({ id: null, ten: '', diaChi: '', sdt: '' })
const { loi, sua, cham, batDauGui, datLoiMayChu, datLai } = useLoiForm(() => ({
  ten: !form.ten.trim() ? 'Vui lòng nhập tên chi nhánh.' : '',
  diaChi: !form.diaChi.trim() ? 'Vui lòng nhập địa chỉ.' : '',
}))
function mo(c) {
  Object.assign(form, { id: c?.id ?? null, ten: c?.ten ?? '', diaChi: c?.diaChi ?? '', sdt: c?.sdt ?? '' })
  datLai()
  moForm.value = true
}
async function luu() {
  if (dangLuu.value || !batDauGui()) return
  if (!(await hoiXacNhan({ title: form.id ? 'Lưu chi nhánh' : 'Thêm chi nhánh', message: `${form.id ? 'Lưu thay đổi của' : 'Mở thêm chi nhánh'} "${form.ten.trim()}"?` }))) return
  dangLuu.value = true
  try {
    const d = { ten: form.ten, diaChi: form.diaChi, sdt: form.sdt }
    ds.value = (await (form.id ? api.put(`/chi-nhanh/${form.id}`, d) : api.post('/chi-nhanh', d))).data
    moForm.value = false
    toast.success(form.id ? 'Đã lưu chi nhánh.' : 'Đã thêm chi nhánh. Hãy xếp nhân viên và chuyển hàng sang.')
    taiChiNhanh()
  } catch (e) {
    if (!datLoiMayChu(e)) toast.error(e.message || 'Không lưu được chi nhánh.')
  } finally {
    dangLuu.value = false
  }
}

async function doiTrangThai(c) {
  if (!(await hoiXacNhan({
    title: c.hoatDong ? 'Ngừng chi nhánh' : 'Mở lại chi nhánh',
    message: c.hoatDong ? `Ngừng "${c.ten}"? Chi nhánh phải hết hàng, hết nhân viên và không còn đơn đang làm.` : `Mở lại "${c.ten}"?`,
    variant: c.hoatDong ? 'danger' : 'primary',
  }))) return
  try {
    ds.value = (await api.put(`/chi-nhanh/${c.id}/trang-thai`)).data
    toast.success(c.hoatDong ? 'Đã ngừng chi nhánh.' : 'Đã mở lại chi nhánh.')
    taiChiNhanh()
  } catch (e) {
    toast.error(e.message || 'Không đổi được trạng thái.')
  }
}

/* ----- Nhân viên ----- */
async function chuyenNv(n, e) {
  const cn = dangMo.value.find((c) => c.id === Number(e.target.value))
  const traLai = () => (e.target.value = n.idChiNhanh)
  if (!(await hoiXacNhan({ title: 'Chuyển chi nhánh', message: `Chuyển ${n.hoTen} (${n.ma}) sang ${cn.ten}? Từ giờ người này bán hàng và giao ca ở ${cn.ten}.` }))) return traLai()
  try {
    nhanVien.value = (await api.put(`/chi-nhanh/nhan-vien/${n.id}`, { idChiNhanh: cn.id })).data
    toast.success(`Đã chuyển ${n.hoTen} sang ${cn.ten}.`)
    ds.value = (await api.get('/chi-nhanh')).data
    taiChiNhanh()
  } catch (err) {
    traLai()
    toast.error(err.message || 'Không chuyển được nhân viên.')
  }
}
</script>

<template>
  <div class="ad-page">
    <section class="ad-card">
      <header class="ad-list-head">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-shop-window"></i></span>
          <div>
            <h2 class="ad-card-title">Danh sách chi nhánh</h2>
            <p class="ad-card-sub">Mỗi chi nhánh có tồn kho, nhân viên, ca và doanh thu riêng.</p>
          </div>
        </div>
        <button type="button" class="ad-btn ad-btn-primary" data-testid="cn-them" @click="mo(null)"><i class="bi bi-plus-lg" aria-hidden="true"></i> Thêm chi nhánh</button>
      </header>
      <div v-if="dangTai" class="ad-empty">Đang tải dữ liệu…</div>
      <div v-else-if="loiTai" class="ad-empty">{{ loiTai }}</div>
      <div v-else class="ad-table-wrap mt-3">
        <div class="ad-table-scroll">
          <table class="ad-table" data-testid="cn-bang">
            <thead>
              <tr><th>Mã</th><th>Tên chi nhánh</th><th>Địa chỉ</th><th>Điện thoại</th><th class="text-center">Nhân viên</th><th class="text-center">Tồn kho</th><th>Trạng thái</th><th class="ad-col-actions">Hành động</th></tr>
            </thead>
            <tbody>
              <tr v-for="c in ds" :key="c.id" :data-ma="c.ma">
                <td><span class="ad-code">{{ c.ma }}</span></td>
                <td class="ad-cell-wrap fw-semibold">{{ c.ten }} <span v-if="c.chinh" class="ad-pill ad-pill-blue ms-1">Chi nhánh chính</span></td>
                <td class="ad-cell-wrap">{{ c.diaChi || '—' }}</td>
                <td class="ad-nowrap">{{ c.sdt || '—' }}</td>
                <td class="text-center">{{ c.soNhanVien }}</td>
                <td class="text-center">{{ c.tonKho }}</td>
                <td><span class="ad-pill" :class="c.hoatDong ? 'ad-pill-green' : 'ad-pill-gray'">{{ c.hoatDong ? 'Đang mở' : 'Đã ngừng' }}</span></td>
                <td class="ad-col-actions">
                  <div class="ad-actions">
                    <button type="button" class="ad-icon-btn" :aria-label="`Sửa ${c.ten}`" title="Sửa" @click="mo(c)"><i class="bi bi-pencil" aria-hidden="true"></i></button>
                    <button v-if="!c.chinh" type="button" class="ad-icon-btn" :aria-label="`${c.hoatDong ? 'Ngừng' : 'Mở lại'} ${c.ten}`" :title="c.hoatDong ? 'Ngừng' : 'Mở lại'" @click="doiTrangThai(c)">
                      <i class="bi" :class="c.hoatDong ? 'bi-pause-circle' : 'bi-play-circle'" aria-hidden="true"></i>
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <section v-if="dangMo.length > 1" class="ad-card">
      <h2 class="ad-card-title">Nhân viên theo chi nhánh</h2>
      <p class="ad-card-sub">Nhân viên bán hàng của chi nhánh mình và nhận ca ở đó. Quản lý xem được mọi chi nhánh; bán tại quầy thì lấy hàng ở chi nhánh được xếp.</p>
      <div class="ad-table-wrap mt-3">
        <div class="ad-table-scroll">
          <table class="ad-table" data-testid="cn-nhan-vien">
            <thead><tr><th>Mã</th><th>Họ tên</th><th>Vai trò</th><th>Chi nhánh</th></tr></thead>
            <tbody>
              <tr v-for="n in nhanVien" :key="n.id" :data-ma="n.ma">
                <td><span class="ad-code">{{ n.ma }}</span></td>
                <td class="ad-cell-wrap">{{ n.hoTen }}</td>
                <td>{{ n.vaiTro || '—' }}</td>
                <td>
                  <select class="form-select ad-control" :value="n.idChiNhanh" :aria-label="`Chi nhánh của ${n.hoTen}`" @change="chuyenNv(n, $event)">
                    <option v-for="c in dangMo" :key="c.id" :value="c.id">{{ c.ten }}</option>
                  </select>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </section>

    <BaseModal v-if="moForm" :title="form.id ? 'Sửa chi nhánh' : 'Thêm chi nhánh'" static-backdrop @close="moForm = false">
      <form id="cn-form" novalidate @submit.prevent="luu">
        <div v-for="o in [{ k: 'ten', nhan: 'Tên chi nhánh', max: 100, bat: true }, { k: 'diaChi', nhan: 'Địa chỉ', max: 255, bat: true }, { k: 'sdt', nhan: 'Số điện thoại', max: 15 }]" :key="o.k" class="mb-3">
          <label class="ad-label" :for="`cn-${o.k}`">{{ o.nhan }} <span v-if="o.bat" class="text-danger">*</span></label>
          <input :id="`cn-${o.k}`" v-model="form[o.k]" type="text" class="form-control ad-control" :class="{ 'is-invalid': loi[o.k] }" :maxlength="o.max" @input="sua(o.k)" @blur="cham(o.k)" />
          <div v-if="loi[o.k]" class="invalid-feedback d-block">{{ loi[o.k] }}</div>
        </div>
      </form>
      <template #footer>
        <button type="button" class="ad-btn" @click="moForm = false">Hủy</button>
        <button type="submit" form="cn-form" class="ad-btn ad-btn-primary" :disabled="dangLuu">Lưu</button>
      </template>
    </BaseModal>
  </div>
</template>
