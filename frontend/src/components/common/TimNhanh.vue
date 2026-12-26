<script setup>
// Tìm nhanh trong trang quản trị (Ctrl+K): mở trang, hóa đơn theo mã, khách theo tên / SĐT, sản phẩm theo tên / mã (chỉ Quản lý sửa được sản phẩm).
// Đặt ở đầu menu trái vì header chỉ để ca làm, thông báo, tài khoản (góp ý của cô).
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import api from '../../services/api'
import { matchesWords } from '../../utils/text'

const props = defineProps({
  trang: { type: Array, default: () => [] }, // [{ nhan, to, icon }] các trang người dùng được vào
  laQuanLy: { type: Boolean, default: false },
})
const MOI_NHOM = 5
const router = useRouter()

const mo = ref(false)
const chu = ref('')
const dangTim = ref(false)
const loi = ref('')
const hoaDon = ref([])
const khach = ref([])
const sanPham = ref([])
const chon = ref(0)
const oTim = ref(null)
let kho = null // danh sách khách, sản phẩm tải một lần cho mỗi lần mở
let hen = null
let lan = 0

const nhom = computed(() => {
  const t = chu.value.trim()
  const trang = props.trang.filter((x) => matchesWords(x.nhan, t)).slice(0, t ? MOI_NHOM : 20)
  return [
    { ten: 'Hóa đơn', muc: hoaDon.value.map((h) => ({ khoa: `h${h.id}`, icon: 'bi-receipt', nhan: h.maHoaDon, phu: h.tenKhachHang || 'Khách lẻ', to: `/hoa-don/${h.id}` })) },
    { ten: 'Khách hàng', muc: khach.value.map((k) => ({ khoa: `k${k.id}`, icon: 'bi-person', nhan: k.hoTen, phu: [k.maKhachHang, k.sdt].filter(Boolean).join(' · '), to: `/khach-hang/${k.id}/sua` })) },
    { ten: 'Sản phẩm', muc: sanPham.value.map((s) => ({ khoa: `s${s.id}`, icon: 'bi-box', nhan: s.ten, phu: s.ma, to: `/san-pham/${s.id}/sua` })) },
    { ten: 'Trang', muc: trang.map((x) => ({ khoa: `t${x.to}`, icon: x.icon, nhan: x.nhan, phu: '', to: x.to })) },
  ].filter((n) => n.muc.length)
})
const phang = computed(() => nhom.value.flatMap((n) => n.muc))
const viTri = computed(() => new Map(phang.value.map((m, i) => [m.khoa, i])))
watch(phang, () => (chon.value = 0))

function xoaKetQua() {
  hoaDon.value = []
  khach.value = []
  sanPham.value = []
}
async function tim() {
  const nay = ++lan
  const t = chu.value.trim()
  loi.value = ''
  if (t.length < 2) {
    xoaKetQua()
    dangTim.value = false
    return
  }
  dangTim.value = true
  try {
    kho ??= Promise.all([api.get('/khach-hang'), props.laQuanLy ? api.get('/san-pham') : { data: [] }])
    // Mã hóa đơn không có dấu cách và phải có số, vd HD960 hoặc 960
    const [[dsKhach, dsSp], hd] = await Promise.all([kho, /^\S*\d\S*$/.test(t) ? api.get('/hoa-don', { params: { maHoaDon: t, page: 0, size: MOI_NHOM } }) : null])
    if (nay !== lan) return
    hoaDon.value = hd?.data?.content ?? []
    khach.value = (dsKhach.data || []).filter((k) => matchesWords([k.hoTen, k.maKhachHang, k.sdt].filter(Boolean).join(' '), t)).slice(0, MOI_NHOM)
    sanPham.value = (dsSp.data || []).filter((s) => matchesWords(`${s.ten} ${s.ma}`, t)).slice(0, MOI_NHOM)
  } catch (e) {
    kho = null
    if (nay === lan) loi.value = e.message || 'Chưa tìm được, bạn thử lại.'
  } finally {
    if (nay === lan) dangTim.value = false
  }
}
watch(chu, () => {
  clearTimeout(hen)
  hen = setTimeout(tim, 200)
})

function moRa() {
  kho = null
  chu.value = ''
  loi.value = ''
  xoaKetQua()
  mo.value = true
  nextTick(() => oTim.value?.focus())
}
function dong() {
  mo.value = false
  lan++
  clearTimeout(hen)
}
function di(m) {
  if (!m) return
  dong()
  router.push(m.to)
}
function phim(e) {
  const n = phang.value.length
  if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
    e.preventDefault()
    if (n) chon.value = (chon.value + (e.key === 'ArrowDown' ? 1 : n - 1)) % n
    nextTick(() => document.getElementById(`tn-muc-${chon.value}`)?.scrollIntoView?.({ block: 'nearest' }))
  } else if (e.key === 'Enter') {
    e.preventDefault()
    di(phang.value[chon.value])
  } else if (e.key === 'Escape') {
    e.stopPropagation()
    dong()
  }
}
function phimTat(e) {
  if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey || e.key?.toLowerCase() !== 'k') return
  e.preventDefault() // trình duyệt dùng Ctrl+K để vào thanh địa chỉ
  if (mo.value) dong()
  else if (!document.querySelector('.modal.show, .modal.d-block')) moRa() // đang mở hộp thoại khác thì không chen vào
}
onMounted(() => document.addEventListener('keydown', phimTat))
onBeforeUnmount(() => {
  document.removeEventListener('keydown', phimTat)
  clearTimeout(hen)
})
</script>

<template>
  <button type="button" class="tn-nut" data-testid="tim-nhanh" @click="moRa">
    <i class="bi bi-search" aria-hidden="true"></i> Tìm nhanh <kbd>Ctrl K</kbd>
  </button>
  <Teleport to="body">
    <div v-if="mo" class="tn-nen" @mousedown.self="dong">
      <div class="tn-hop" role="dialog" aria-modal="true" aria-label="Tìm nhanh">
        <div class="tn-o">
          <i class="bi bi-search" aria-hidden="true"></i>
          <input
            ref="oTim"
            v-model="chu"
            type="text"
            placeholder="Mã hóa đơn, tên hoặc SĐT khách, sản phẩm, tên trang"
            autocomplete="off"
            role="combobox"
            aria-expanded="true"
            aria-controls="tn-ds"
            :aria-activedescendant="phang.length ? `tn-muc-${chon}` : undefined"
            aria-label="Tìm nhanh"
            data-testid="tim-nhanh-o"
            @keydown="phim"
          />
          <span v-if="dangTim" class="spinner-border spinner-border-sm text-secondary" aria-hidden="true"></span>
        </div>
        <div id="tn-ds" class="tn-ds" role="listbox" aria-label="Kết quả">
          <p v-if="loi" class="tn-trong text-danger">{{ loi }}</p>
          <p v-else-if="!phang.length && !dangTim" class="tn-trong">Không tìm thấy kết quả nào.</p>
          <template v-for="n in nhom" :key="n.ten">
            <div class="tn-nhom">{{ n.ten }}</div>
            <button
              v-for="m in n.muc"
              :id="`tn-muc-${viTri.get(m.khoa)}`"
              :key="m.khoa"
              type="button"
              role="option"
              tabindex="-1"
              class="tn-muc"
              :class="{ on: viTri.get(m.khoa) === chon }"
              :aria-selected="viTri.get(m.khoa) === chon"
              :data-to="m.to"
              @mousemove="chon = viTri.get(m.khoa)"
              @click="di(m)"
            >
              <i class="bi" :class="m.icon" aria-hidden="true"></i>
              <span class="tn-ten">{{ m.nhan }}</span>
              <small>{{ m.phu }}</small>
            </button>
          </template>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.tn-nut {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  margin-bottom: 8px;
  padding: 8px 12px;
  font-size: 0.88rem;
  color: #64748b;
  background: #f6f8fb;
  border: 1px solid #e6eaf0;
  border-radius: 10px;
}
.tn-nut:hover {
  background: #eef2f7;
}
.tn-nut kbd {
  margin-left: auto;
  color: #64748b;
  background: #fff;
  border: 1px solid #e6eaf0;
}
.tn-nen {
  position: fixed;
  inset: 0;
  z-index: 1090;
  padding: 12vh 16px 16px;
  background: rgba(15, 23, 42, 0.45);
}
.tn-hop {
  max-width: 600px;
  margin: 0 auto;
  overflow: hidden;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 24px 60px rgba(15, 23, 42, 0.3);
}
.tn-o {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 18px;
  color: #64748b;
  border-bottom: 1px solid #eef1f5;
}
.tn-o input {
  flex: 1;
  min-width: 0;
  color: #0f172a;
  border: 0;
  outline: 0;
}
.tn-ds {
  max-height: 55vh;
  padding: 8px;
  overflow-y: auto;
}
.tn-nhom {
  padding: 8px 10px 4px;
  font-size: 0.75rem;
  font-weight: 600;
  color: #64748b;
}
.tn-muc {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  text-align: left;
  background: transparent;
  border: 0;
  border-radius: 10px;
}
.tn-muc.on {
  background: #eaf3fe;
}
.tn-ten {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tn-muc small {
  flex-shrink: 0;
  color: #64748b;
}
.tn-trong {
  margin: 0;
  padding: 24px;
  text-align: center;
  color: #64748b;
}
</style>
