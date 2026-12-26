<script setup>
// Cài đặt → Hạng thành viên (chỉ Quản lý): mức chi tiêu lên hạng, ưu đãi từng hạng, và nút tặng phiếu ưu đãi của tháng.
// Hạng tính từ đơn Hoàn thành; ưu đãi phát bằng phiếu giảm giá cá nhân nên quầy và web dùng theo luật phiếu sẵn có.
// Cùng cách làm với màn Cài đặt free ship: mở ra chỉ để xem, bấm "Chỉnh sửa" mới hiện ô nhập.
import { computed, onMounted, reactive, ref } from 'vue'
import MoneyInput from '../common/MoneyInput.vue'
import StatusSwitch from '../common/StatusSwitch.vue'
import HangPill from '../common/HangPill.vue'
import { useLoiForm } from '../../composables/useLoiForm'
import { useToast } from '../../composables/useToast'
import { useSuKien } from '../../composables/useSuKien'
import { hoiXacNhan } from '../../composables/useXacNhan'
import { CHU_DE } from '../../services/suKien'
import { hangThanhVienService } from '../../services/hangThanhVienService'
import { formatMoney, formatNgayGio } from '../../utils/format'

const TIEN_TOI_DA = 10_000_000_000 // các giới hạn dưới đây bằng backend CaiDatHangThanhVien
const GIAM_TOI_DA = 100_000_000
const DON_TOI_THIEU_TOI_DA = 1_000_000_000

const toast = useToast()
const dangTai = ref(true)
const loiTai = ref('')
const daLuu = ref({ bat: false, tuTang: false, xet12Thang: false, giaTriDiem: 0, soNgayHan: 30, tienMotDiem: 10_000, capNhatLuc: null, hang: [] })
const dangSua = ref(false)
const dangLuu = ref(false)
const dangTang = ref(false)
const form = reactive({ bat: false, tuTang: false, xet12Thang: false, giaTriDiem: '', soNgayHan: '', hang: [] })
const GIA_TRI_DIEM_TOI_DA = 1000

const trong = (v) => v === '' || v === null || v === undefined
const { loi, sua, cham, batDauGui, datLoiMayChu, xoaLoiMayChu, datLai } = useLoiForm(() => {
  const e = {}
  const n = form.soNgayHan
  if (!/^\d+$/.test(String(n)) || Number(n) < 1 || Number(n) > 365) e.soNgayHan = 'Hạn dùng phiếu từ 1 đến 365 ngày.'
  const d = form.giaTriDiem
  if (!/^\d+$/.test(String(d)) || Number(d) > GIA_TRI_DIEM_TOI_DA || Number(d) % 10) e.giaTriDiem = 'Mỗi điểm đổi được từ 0 đến 1.000 ₫, chia hết cho 10 (0 là không cho đổi điểm).'
  form.hang.forEach((h, i) => {
    const o = (k) => `${h.ma}.${k}`
    const truoc = form.hang[i - 1]
    if (trong(h.tuTien) || Number(h.tuTien) < 1) e[o('tuTien')] = 'Nhập mức chi tiêu lớn hơn 0.'
    else if (Number(h.tuTien) > TIEN_TOI_DA) e[o('tuTien')] = 'Số tiền quá lớn.'
    else if (truoc && !trong(truoc.tuTien) && Number(h.tuTien) <= Number(truoc.tuTien)) e[o('tuTien')] = `Phải lớn hơn mức của hạng ${truoc.ten}.`
    if (!/^\d+$/.test(String(h.phanTram)) || Number(h.phanTram) < 1 || Number(h.phanTram) > 100) e[o('phanTram')] = 'Phần trăm giảm từ 1 đến 100.'
    if (trong(h.donToiThieu)) e[o('donToiThieu')] = 'Nhập đơn tối thiểu (0 nếu không yêu cầu).'
    else if (Number(h.donToiThieu) > DON_TOI_THIEU_TOI_DA) e[o('donToiThieu')] = 'Đơn tối thiểu không quá 1.000.000.000 ₫.'
    if (trong(h.giamToiDa) || Number(h.giamToiDa) < 1000) e[o('giamToiDa')] = 'Giảm tối đa từ 1.000 ₫.'
    else if (Number(h.giamToiDa) > GIAM_TOI_DA) e[o('giamToiDa')] = 'Giảm tối đa không quá 100.000.000 ₫.'
    else if (Number(h.donToiThieu) > 0 && Number(h.giamToiDa) > Number(h.donToiThieu)) e[o('giamToiDa')] = 'Giảm tối đa không được lớn hơn đơn tối thiểu.'
  })
  return e
})

const COT = ['tuTien', 'phanTram', 'giamToiDa', 'donToiThieu']
const coThayDoi = computed(
  () =>
    form.bat !== daLuu.value.bat ||
    form.tuTang !== !!daLuu.value.tuTang ||
    form.xet12Thang !== !!daLuu.value.xet12Thang ||
    String(form.giaTriDiem) !== String(daLuu.value.giaTriDiem ?? 0) ||
    String(form.soNgayHan) !== String(daLuu.value.soNgayHan) ||
    form.hang.some((h, i) => COT.some((c) => String(h[c]) !== String(daLuu.value.hang[i]?.[c]))),
)
const tongChuaNhan = computed(() => daLuu.value.hang.reduce((s, h) => s + (Number(h.chuaNhan) || 0), 0))

function datForm() {
  form.bat = daLuu.value.bat
  form.tuTang = !!daLuu.value.tuTang
  form.xet12Thang = !!daLuu.value.xet12Thang
  form.giaTriDiem = daLuu.value.giaTriDiem ?? 0
  form.soNgayHan = daLuu.value.soNgayHan
  form.hang = daLuu.value.hang.map(({ ma, ten, tuTien, phanTram, giamToiDa, donToiThieu }) => ({ ma, ten, tuTien, phanTram, giamToiDa, donToiThieu }))
}

async function tai() {
  try {
    daLuu.value = await hangThanhVienService.xemCaiDat()
    loiTai.value = ''
  } catch (e) {
    loiTai.value = e.message || 'Không tải được cài đặt.'
  } finally {
    dangTai.value = false
  }
}
onMounted(tai)
// Có đơn hoàn thành / phiếu mới / quản lý khác đổi cài đặt: đếm lại, trừ khi đang sửa
useSuKien([CHU_DE.CAI_DAT, CHU_DE.HOA_DON, CHU_DE.KHACH_HANG, CHU_DE.PHIEU_GIAM_GIA], () => {
  if (!dangSua.value && !dangLuu.value && !dangTang.value) tai()
})

function moSua() {
  datForm()
  datLai()
  dangSua.value = true
}
function huySua() {
  xoaLoiMayChu()
  dangSua.value = false
}
function nhap(h, cot, v) {
  h[cot] = v
  sua(`${h.ma}.${cot}`)
}
function nhapSo(e, gan, soChu = 3) {
  e.target.value = String(e.target.value).replace(/\D/g, '').slice(0, soChu)
  gan(e.target.value)
}

async function luu() {
  if (dangLuu.value || !batDauGui()) return
  const batTuTang = form.tuTang && !daLuu.value.tuTang
  const message = form.bat
    ? 'Hạng của khách được tính lại ngay theo mức mới. Phiếu ưu đãi đã tặng không đổi.' +
      (batTuTang ? ' Tự tặng phiếu được bật: trong vòng 1 giờ (từ 8:00 đến 21:00) hệ thống tặng phiếu cho khách chưa nhận tháng này và gửi thư báo.' : '')
    : 'Tắt hạng thành viên: hạng không còn hiện ở danh sách khách, bán quầy và tài khoản của khách. Phiếu ưu đãi đã tặng vẫn dùng được.'
  if (!(await hoiXacNhan({ title: 'Lưu cài đặt hạng thành viên?', message, confirmText: 'Lưu' }))) return
  dangLuu.value = true
  try {
    daLuu.value = await hangThanhVienService.luuCaiDat({
      bat: form.bat,
      tuTang: form.tuTang,
      xet12Thang: form.xet12Thang,
      giaTriDiem: Number(form.giaTriDiem),
      soNgayHan: Number(form.soNgayHan),
      hang: form.hang.map((h) => ({ ma: h.ma, tuTien: Number(h.tuTien), phanTram: Number(h.phanTram), giamToiDa: Number(h.giamToiDa), donToiThieu: Number(h.donToiThieu) })),
    })
    dangSua.value = false
    toast.success('Đã lưu cài đặt hạng thành viên.')
  } catch (e) {
    if (!datLoiMayChu(e)) toast.error(e.message || 'Không lưu được cài đặt. Vui lòng thử lại.')
  } finally {
    dangLuu.value = false
  }
}

async function tangPhieu() {
  if (dangTang.value) return
  const chiTiet = daLuu.value.hang.filter((h) => h.chuaNhan > 0).map((h) => `${h.ten} ${h.chuaNhan} khách`).join(', ')
  const ok = await hoiXacNhan({
    title: 'Tặng phiếu ưu đãi tháng này?',
    message: `Tạo phiếu giảm giá cá nhân cho ${tongChuaNhan.value} khách chưa nhận (${chiTiet}), dùng trong ${daLuu.value.soNgayHan} ngày. Khách có email sẽ nhận thư báo.`,
    confirmText: 'Tặng phiếu',
  })
  if (!ok) return
  dangTang.value = true
  try {
    const kq = await hangThanhVienService.tangPhieu()
    toast.success(`Đã tặng phiếu cho ${kq.tongKhach} khách: ${kq.phieu.map((p) => p.maPhieu).join(', ')}.`)
  } catch (e) {
    toast.error(e.message || 'Không tặng được phiếu. Vui lòng thử lại.')
  } finally {
    dangTang.value = false
    tai()
  }
}
</script>

<template>
  <div class="ad-page">
    <section v-if="dangTai" class="ad-card"><div class="ad-empty">Đang tải dữ liệu…</div></section>
    <section v-else-if="loiTai" class="ad-card"><div class="ad-empty">{{ loiTai }}</div></section>

    <template v-else>
      <section class="ad-card" data-testid="ch-cai-dat">
        <header class="ad-list-head">
          <div class="ad-card-head">
            <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-award"></i></span>
            <h2 class="ad-card-title">Hạng thành viên</h2>
            <span class="ad-pill" :class="daLuu.bat ? 'ad-pill-green' : 'ad-pill-red'" data-testid="ch-trang-thai">{{ daLuu.bat ? 'Đang bật' : 'Đang tắt' }}</span>
          </div>
          <button v-if="!dangSua" type="button" class="ad-btn ad-btn-primary" data-testid="ch-sua" @click="moSua">
            <i class="bi bi-pencil-square" aria-hidden="true"></i> Chỉnh sửa
          </button>
        </header>

        <p class="ch-tom-tat">
          Chi tiêu là tiền hàng của các đơn <strong>Hoàn thành</strong> sau khi trừ giảm giá, không tính phí vận chuyển. Đơn hoàn tiền tự trừ lại.
          Hạng xét theo chi tiêu <strong>{{ daLuu.xet12Thang ? '12 tháng gần nhất' : 'từ trước tới nay' }}</strong>.
          Mỗi {{ formatMoney(daLuu.tienMotDiem) }} được 1 điểm,
          <template v-if="daLuu.giaTriDiem">khách tự đổi điểm lấy phiếu giảm giá trên web: 1 điểm = {{ formatMoney(daLuu.giaTriDiem) }}, ví dụ 500 điểm được phiếu {{ formatMoney(500 * daLuu.giaTriDiem) }}.</template>
          <template v-else>đang không cho đổi điểm lấy phiếu.</template>
        </p>

        <form novalidate @submit.prevent="luu">
          <div v-if="dangSua" class="ch-dong">
            <div>
              <div class="fw-semibold">Dùng hạng thành viên</div>
              <small class="text-muted">{{ form.bat ? 'Bật' : 'Tắt' }}</small>
            </div>
            <StatusSwitch :on="form.bat" label="Bật / tắt hạng thành viên" data-testid="ch-bat" @toggle="form.bat = !form.bat" />
          </div>

          <div class="ad-table-wrap">
            <div class="ad-table-scroll">
              <table class="ad-table ch-bang">
                <thead>
                  <tr>
                    <th>Hạng</th>
                    <th>Chi tiêu từ</th>
                    <th>Phiếu giảm</th>
                    <th>Giảm tối đa</th>
                    <th>Đơn tối thiểu</th>
                    <template v-if="!dangSua">
                      <th>Số khách</th>
                      <th>Chưa nhận phiếu tháng này</th>
                    </template>
                  </tr>
                </thead>
                <tbody v-if="!dangSua">
                  <tr v-for="h in daLuu.hang" :key="h.ma" :data-hang="h.ma">
                    <td><HangPill :ma="h.ma" :ten="h.ten" /></td>
                    <td class="ad-nowrap fw-semibold">{{ formatMoney(h.tuTien) }}</td>
                    <td>{{ h.phanTram }}%</td>
                    <td class="ad-nowrap">{{ formatMoney(h.giamToiDa) }}</td>
                    <td class="ad-nowrap">{{ h.donToiThieu ? formatMoney(h.donToiThieu) : 'Không yêu cầu' }}</td>
                    <td>{{ h.soKhach }}</td>
                    <td>{{ h.chuaNhan }}</td>
                  </tr>
                </tbody>
                <tbody v-else>
                  <tr v-for="h in form.hang" :key="h.ma" :data-hang="h.ma">
                    <td><HangPill :ma="h.ma" :ten="h.ten" /></td>
                    <td @focusout="cham(`${h.ma}.tuTien`)">
                      <MoneyInput :id="`ch-${h.ma}-tu`" :model-value="h.tuTien" :invalid="!!loi[`${h.ma}.tuTien`]" :aria-label="`Chi tiêu từ của hạng ${h.ten}`" @update:model-value="nhap(h, 'tuTien', $event)" />
                      <p v-if="loi[`${h.ma}.tuTien`]" class="ad-error">{{ loi[`${h.ma}.tuTien`] }}</p>
                    </td>
                    <td>
                      <input :id="`ch-${h.ma}-pt`" :value="h.phanTram" class="form-control ad-control ch-so" :class="{ 'is-invalid': loi[`${h.ma}.phanTram`] }" inputmode="numeric" :aria-label="`Phần trăm giảm của hạng ${h.ten}`" @input="nhapSo($event, (v) => nhap(h, 'phanTram', v))" @blur="cham(`${h.ma}.phanTram`)" />
                      <p v-if="loi[`${h.ma}.phanTram`]" class="ad-error">{{ loi[`${h.ma}.phanTram`] }}</p>
                    </td>
                    <td @focusout="cham(`${h.ma}.giamToiDa`)">
                      <MoneyInput :id="`ch-${h.ma}-max`" :model-value="h.giamToiDa" :invalid="!!loi[`${h.ma}.giamToiDa`]" :aria-label="`Giảm tối đa của hạng ${h.ten}`" @update:model-value="nhap(h, 'giamToiDa', $event)" />
                      <p v-if="loi[`${h.ma}.giamToiDa`]" class="ad-error">{{ loi[`${h.ma}.giamToiDa`] }}</p>
                    </td>
                    <td @focusout="cham(`${h.ma}.donToiThieu`)">
                      <MoneyInput :id="`ch-${h.ma}-min`" :model-value="h.donToiThieu" :invalid="!!loi[`${h.ma}.donToiThieu`]" :aria-label="`Đơn tối thiểu của hạng ${h.ten}`" @update:model-value="nhap(h, 'donToiThieu', $event)" />
                      <p v-if="loi[`${h.ma}.donToiThieu`]" class="ad-error">{{ loi[`${h.ma}.donToiThieu`] }}</p>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          <template v-if="dangSua">
            <div class="ch-han">
              <label class="ad-label" for="ch-han">Phiếu ưu đãi dùng được trong (ngày) <span class="ad-required">*</span></label>
              <input id="ch-han" :value="form.soNgayHan" class="form-control ad-control ch-so" :class="{ 'is-invalid': loi.soNgayHan }" inputmode="numeric" @input="nhapSo($event, (v) => { form.soNgayHan = v; sua('soNgayHan') })" @blur="cham('soNgayHan')" />
              <p v-if="loi.soNgayHan" class="ad-error">{{ loi.soNgayHan }}</p>
            </div>
            <div class="ch-han">
              <label class="ad-label" for="ch-diem">1 điểm đổi được (₫) <span class="ad-required">*</span></label>
              <input id="ch-diem" :value="form.giaTriDiem" class="form-control ad-control ch-so" :class="{ 'is-invalid': loi.giaTriDiem }" inputmode="numeric" @input="nhapSo($event, (v) => { form.giaTriDiem = v; sua('giaTriDiem') }, 4)" @blur="cham('giaTriDiem')" />
              <p v-if="loi.giaTriDiem" class="ad-error">{{ loi.giaTriDiem }}</p>
              <p v-else class="ad-hint mb-0">Khách đổi 500, 1.000 hoặc 2.000 điểm lấy phiếu tiền mặt, dùng cho đơn từ 10 lần tiền giảm. Nhập 0 để không cho đổi điểm.</p>
            </div>
            <div class="ch-dong mt-3">
              <div>
                <div class="fw-semibold">Xét hạng theo 12 tháng gần nhất</div>
                <small class="text-muted">Bật: khách lâu không mua sẽ tụt hạng. Tắt: tính mọi đơn từ trước tới nay. Điểm tích lũy không đổi.</small>
              </div>
              <StatusSwitch :on="form.xet12Thang" label="Bật / tắt xét hạng theo 12 tháng gần nhất" data-testid="ch-12-thang" @toggle="form.xet12Thang = !form.xet12Thang" />
            </div>
            <div class="ch-dong mt-3">
              <div>
                <div class="fw-semibold">Tự tặng phiếu mỗi tháng</div>
                <small class="text-muted">Đầu tháng, hoặc khi khách vừa lên hạng, hệ thống tự tạo phiếu và gửi thư (từ 8:00 đến 21:00). Mỗi khách một phiếu mỗi hạng trong tháng.</small>
              </div>
              <StatusSwitch :on="form.tuTang" label="Bật / tắt tự tặng phiếu mỗi tháng" data-testid="ch-tu-tang" @toggle="form.tuTang = !form.tuTang" />
            </div>
            <div class="ch-chan">
              <button type="button" class="ad-btn" :disabled="dangLuu" data-testid="ch-huy" @click="huySua">Hủy</button>
              <button type="submit" class="ad-btn ad-btn-primary" :disabled="dangLuu || !coThayDoi" data-testid="ch-luu">
                <span v-if="dangLuu" class="spinner-border spinner-border-sm" aria-hidden="true"></span>
                <i v-else class="bi bi-save" aria-hidden="true"></i> Lưu cài đặt
              </button>
            </div>
          </template>
        </form>
        <p v-if="!dangSua" class="ad-hint mt-3 mb-0">
          Cập nhật lần cuối: {{ daLuu.capNhatLuc ? formatNgayGio(daLuu.capNhatLuc) : 'Chưa chỉnh sửa (đang dùng mức mặc định)' }}
        </p>
      </section>

      <section v-if="daLuu.bat && !dangSua" class="ad-card" data-testid="ch-tang">
        <div class="ad-card-head">
          <span class="ad-icon-box" aria-hidden="true"><i class="bi bi-gift"></i></span>
          <h2 class="ad-card-title">Phiếu ưu đãi tháng này</h2>
          <span class="ad-pill" :class="daLuu.tuTang ? 'ad-pill-green' : 'ad-pill-gray'" data-testid="ch-tu-tang-nhan">{{ daLuu.tuTang ? 'Tự tặng: đang bật' : 'Tự tặng: đang tắt' }}</span>
        </div>
        <p class="ch-tom-tat">
          Mỗi khách nhận 1 phiếu cá nhân theo hạng, dùng trong {{ daLuu.soNgayHan }} ngày, ở quầy và trên web. Bấm lại trong tháng chỉ tặng cho khách mới đạt hạng, không tặng trùng.
        </p>
        <button type="button" class="ad-btn ad-btn-primary" :disabled="dangTang || !tongChuaNhan" data-testid="ch-tang-phieu" @click="tangPhieu">
          <span v-if="dangTang" class="spinner-border spinner-border-sm" aria-hidden="true"></span>
          <i v-else class="bi bi-gift" aria-hidden="true"></i>
          {{ tongChuaNhan ? `Tặng phiếu cho ${tongChuaNhan} khách` : 'Không còn khách nào cần tặng' }}
        </button>
      </section>
    </template>
  </div>
</template>

<style scoped>
.ch-tom-tat {
  margin: 0.75rem 0 1rem;
  padding: 0.7rem 0.9rem;
  border-radius: 10px;
  background: var(--fs-primary-soft, #e7f1fd);
  font-size: 0.9rem;
}
.ch-dong {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.75rem 1rem;
  margin-bottom: 1rem;
  background: var(--fs-surface, #f7f9fc);
  border-radius: 12px;
}
.ch-bang td {
  vertical-align: top;
}
.ch-so {
  max-width: 110px;
}
.ch-han {
  margin-top: 1rem;
}
.ch-chan {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
}
</style>
