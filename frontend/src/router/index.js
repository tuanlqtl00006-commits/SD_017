import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'
import ClientLayout from '../layouts/ClientLayout.vue'
import { THUOC_TINH_LIST } from '../constants/thuocTinh'
import { useAuth } from '../composables/useAuth'
import { useToast } from '../composables/useToast'
import { useGiaoCa } from '../composables/useGiaoCa'
import { duongDanQuayLaiAnToan, khuVucTuDuongDan } from '../services/phien'

// meta.roles: vai trò được vào trang ('quan-ly' | 'nhan-vien' | 'thu-ngan'); meta.congKhai: trang không cần đăng nhập.
const QL = ['quan-ly']
const NV = ['nhan-vien', 'thu-ngan', 'quan-ly']

// meta.title / meta.parent: hiển thị trên header (kiểu "Quản lý giảm giá / Phiếu giảm giá").
const routes = [
  // Link riêng vào trang quản trị: /admin (nếu đã đăng nhập thì vào trang chủ nghiệp vụ, chưa thì vào /dang-nhap)
  {
    path: '/admin',
    name: 'admin',
    redirect: () => {
      const auth = useAuth()
      auth.chonKhuVuc('admin')
      return auth.daDangNhap.value ? auth.trangChu() : '/dang-nhap'
    },
  },
  {
    path: '/admin/dang-nhap',
    redirect: '/dang-nhap',
  },
  {
    path: '/',
    component: MainLayout,
    children: [
      // Mở link gốc trang web (/) chuyển thẳng sang Cửa hàng online (/shop) riêng biệt, không vào trang đăng nhập
      {
        path: '',
        name: 'trang-chu-goc',
        redirect: '/shop',
        meta: { congKhai: true },
      },
      {
        path: 'thong-ke',
        name: 'thong-ke',
        component: () => import('../components/ThongKe.vue'),
        meta: { title: 'Thống kê', roles: QL },
      },
      {
        path: 'thong-ke/so-sanh',
        name: 'thong-ke-so-sanh',
        component: () => import('../components/thongKe/ThongKeSoSanh.vue'),
        meta: { parent: 'Thống kê', parentTo: '/thong-ke', title: 'So sánh doanh thu', roles: QL },
      },
      {
        path: 'hoa-don',
        name: 'hoa-don',
        component: () => import('../components/HoaDonManager.vue'),
        meta: { title: 'Hóa đơn', roles: NV },
      },
      {
        path: 'hoa-don/:id',
        name: 'hoa-don-chi-tiet',
        component: () => import('../components/HoaDonChiTiet.vue'),
        meta: { parent: 'Hóa đơn', parentTo: '/hoa-don', title: 'Chi tiết hóa đơn', roles: NV },
      },
      {
        path: 'san-pham',
        name: 'san-pham',
        component: () => import('../components/SanPhamManager.vue'),
        meta: { parent: 'Quản lý sản phẩm', title: 'Sản phẩm', roles: QL },
      },
      // Thêm / sửa sản phẩm là một trang riêng (có nút "Quay lại danh sách"), giống video
      {
        path: 'san-pham/them',
        name: 'san-pham-them',
        component: () => import('../components/sanPham/SanPhamFormPage.vue'),
        meta: { parent: 'Sản phẩm', parentTo: '/san-pham', title: 'Thêm sản phẩm', roles: QL },
      },
      {
        path: 'san-pham/:id(\\d+)/sua',
        name: 'san-pham-sua',
        component: () => import('../components/sanPham/SanPhamFormPage.vue'),
        meta: { parent: 'Sản phẩm', parentTo: '/san-pham', title: 'Chỉnh sửa sản phẩm', roles: QL },
      },
      {
        path: 'san-pham/bien-the',
        name: 'bien-the-san-pham',
        component: () => import('../components/BienTheManager.vue'),
        meta: { parent: 'Quản lý sản phẩm', title: 'Biến thể sản phẩm', roles: QL },
      },
      {
        path: 'san-pham/nhap-hang',
        name: 'goi-y-nhap-hang',
        component: () => import('../components/sanPham/GoiYNhapHangPage.vue'),
        meta: { parent: 'Quản lý sản phẩm', title: 'Gợi ý nhập hàng', roles: QL },
      },
      // 9 bảng thuộc tính (danh mục, thương hiệu, xuất xứ, chất liệu, độ cứng, điểm cân bằng, màu sắc, trọng lượng, chu vi)
      // dùng chung một trang; loại thuộc tính lấy từ meta.attr.
      ...THUOC_TINH_LIST.map((t) => ({
        path: `san-pham/${t.slug}`,
        name: `thuoc-tinh-${t.slug}`,
        component: () => import('../components/ThuocTinhManager.vue'),
        meta: { parent: 'Danh sách thuộc tính', title: t.label, attr: t.slug, roles: QL },
      })),
      {
        path: 'khach-hang',
        name: 'khach-hang',
        component: () => import('../components/KhachHangManager.vue'),
        meta: { title: 'Khách hàng', roles: NV },
      },
      // Thêm / sửa khách hàng là trang riêng (có nút "Quay lại"); form sửa kiểm tra dữ liệu y hệt form thêm
      {
        path: 'khach-hang/them',
        name: 'khach-hang-them',
        component: () => import('../components/khachHang/KhachHangFormPage.vue'),
        meta: { parent: 'Khách hàng', parentTo: '/khach-hang', title: 'Thêm khách hàng', roles: NV },
      },
      {
        path: 'khach-hang/lau-chua-mua',
        name: 'khach-lau-chua-mua',
        component: () => import('../components/khachHang/KhachLauChuaMuaPage.vue'),
        meta: { parent: 'Khách hàng', parentTo: '/khach-hang', title: 'Khách lâu chưa mua', roles: QL },
      },
      {
        path: 'khach-hang/:id(\\d+)/sua',
        name: 'khach-hang-sua',
        component: () => import('../components/khachHang/KhachHangFormPage.vue'),
        meta: { parent: 'Khách hàng', parentTo: '/khach-hang', title: 'Chỉnh sửa khách hàng', roles: NV },
      },
      {
        path: 'dot-giam-gia',
        name: 'dot-giam-gia',
        component: () => import('../components/DotGiamGiaManager.vue'),
        meta: { parent: 'Quản lý giảm giá', title: 'Đợt giảm giá', roles: QL },
      },
      {
        path: 'dot-giam-gia/them',
        name: 'dot-giam-gia-them',
        component: () => import('../components/dotGiamGia/DotGiamGiaFormPage.vue'),
        meta: { parent: 'Đợt giảm giá', parentTo: '/dot-giam-gia', title: 'Thêm đợt giảm giá', roles: QL },
      },
      {
        path: 'dot-giam-gia/:id(\\d+)',
        name: 'dot-giam-gia-chi-tiet',
        component: () => import('../components/dotGiamGia/DotGiamGiaFormPage.vue'),
        meta: { parent: 'Đợt giảm giá', parentTo: '/dot-giam-gia', title: 'Chi tiết đợt giảm giá', roles: QL },
      },
      {
        path: 'phieu-giam-gia',
        name: 'phieu-giam-gia',
        component: () => import('../components/PhieuGiamGiaManager.vue'),
        meta: { parent: 'Quản lý giảm giá', title: 'Phiếu giảm giá', roles: QL },
      },
      {
        path: 'phieu-giam-gia/hieu-qua',
        name: 'hieu-qua-phieu',
        component: () => import('../components/phieuGiamGia/HieuQuaPhieuPage.vue'),
        meta: { parent: 'Phiếu giảm giá', parentTo: '/phieu-giam-gia', title: 'Hiệu quả phiếu giảm giá', roles: QL },
      },
      {
        path: 'phieu-giam-gia/them',
        name: 'phieu-giam-gia-them',
        component: () => import('../components/phieuGiamGia/PhieuGiamGiaFormPage.vue'),
        meta: { parent: 'Phiếu giảm giá', parentTo: '/phieu-giam-gia', title: 'Thêm phiếu giảm giá', roles: QL },
      },
      {
        path: 'phieu-giam-gia/:id(\\d+)/sua',
        name: 'phieu-giam-gia-sua',
        component: () => import('../components/phieuGiamGia/PhieuGiamGiaFormPage.vue'),
        meta: { parent: 'Phiếu giảm giá', parentTo: '/phieu-giam-gia', title: 'Chỉnh sửa phiếu giảm giá', roles: QL },
      },
      {
        path: 'nhan-vien',
        name: 'nhan-vien',
        component: () => import('../components/NhanVienManager.vue'),
        meta: { title: 'Nhân viên', roles: QL },
      },
      {
        path: 'chi-nhanh',
        name: 'chi-nhanh',
        component: () => import('../components/chiNhanh/ChiNhanhPage.vue'),
        meta: { parent: 'Chi nhánh', title: 'Danh sách chi nhánh', roles: QL },
      },
      {
        path: 'chi-nhanh/ton-kho',
        name: 'chi-nhanh-ton-kho',
        component: () => import('../components/chiNhanh/TonKhoChiNhanhPage.vue'),
        meta: { parent: 'Chi nhánh', title: 'Tồn kho chi nhánh', roles: NV },
      },
      {
        path: 'chi-nhanh/chuyen-hang',
        name: 'chuyen-hang',
        component: () => import('../components/chiNhanh/ChuyenHangPage.vue'),
        meta: { parent: 'Chi nhánh', title: 'Chuyển hàng', roles: NV },
      },
      // Thêm nhân viên và xem / sửa chi tiết là trang riêng, giống video
      {
        path: 'nhan-vien/them',
        name: 'nhan-vien-them',
        component: () => import('../components/nhanVien/NhanVienFormPage.vue'),
        meta: { parent: 'Nhân viên', parentTo: '/nhan-vien', title: 'Thêm nhân viên', roles: QL },
      },
      {
        path: 'nhan-vien/:id(\\d+)',
        name: 'nhan-vien-chi-tiet',
        component: () => import('../components/nhanVien/NhanVienFormPage.vue'),
        meta: { parent: 'Nhân viên', parentTo: '/nhan-vien', title: 'Chi tiết nhân viên', roles: QL },
      },
      // ===== Giai đoạn 3 =====
      {
        path: 'ban-hang',
        name: 'ban-hang',
        component: () => import('../components/banHang/BanHangPage.vue'),
        meta: { title: 'Bán hàng tại quầy', roles: NV },
      },
      // ===== Ca làm việc / giao ca (nhận ca, giao ca ở nút "Ca làm việc" trên header) =====
      {
        path: 'giao-ca',
        name: 'giao-ca',
        component: () => import('../components/giaoCa/GiaoCaLichSuPage.vue'),
        meta: { parent: 'Quản lý lịch làm', title: 'Lịch sử giao ca', roles: NV },
      },
      // Lịch ca làm (lịch của mình) đã gộp vào trang Lịch làm việc
      { path: 'lich-cua-toi', redirect: { path: '/lich-lam-viec', query: { tab: 'cua-toi' } } },
      {
        path: 'lich-lam-viec',
        name: 'lich-lam-viec',
        component: () => import('../components/lichLamViec/LichLamViecPage.vue'),
        meta: { parent: 'Quản lý lịch làm', title: 'Lịch làm việc', roles: NV },
      },
      // ===== Cài đặt cửa hàng (chỉ quản lý): ngưỡng miễn phí vận chuyển theo giá trị đơn =====
      {
        path: 'cai-dat/free-ship',
        name: 'cai-dat-free-ship',
        component: () => import('../components/caiDat/CaiDatFreeShipPage.vue'),
        meta: { parent: 'Cài đặt', title: 'Cài đặt free ship', roles: QL },
      },
      {
        path: 'cai-dat/hang-thanh-vien',
        name: 'cai-dat-hang-thanh-vien',
        component: () => import('../components/caiDat/CaiDatHangPage.vue'),
        meta: { parent: 'Cài đặt', title: 'Hạng thành viên', roles: QL },
      },
      {
        path: 'cai-dat/giao-hang-nhanh',
        name: 'cai-dat-giao-hang-nhanh',
        component: () => import('../components/caiDat/CaiDatGhnPage.vue'),
        meta: { parent: 'Cài đặt', title: 'Giao Hàng Nhanh', roles: QL },
      },
      {
        path: 'cai-dat/tro-ly-ai',
        name: 'cai-dat-tro-ly-ai',
        component: () => import('../components/caiDat/CaiDatAiPage.vue'),
        meta: { parent: 'Cài đặt', title: 'Trợ lý AI', roles: QL },
      },
      // ===== Hỗ trợ trực tuyến: chat với khách (trợ lý ảo chuyển sang) =====
      {
        path: 'ho-tro-truc-tuyen',
        name: 'ho-tro-truc-tuyen',
        component: () => import('../components/chat/HoTroTrucTuyenPage.vue'),
        meta: { title: 'Hỗ trợ trực tuyến', roles: NV },
      },
      // Tổng hợp đánh giá của khách sau chat (góp ý 16/11): chuyển hướng vào tab Đánh giá hỗ trợ trong Hỗ trợ trực tuyến
      {
        path: 'danh-gia-ho-tro',
        name: 'danh-gia-ho-tro',
        redirect: '/ho-tro-truc-tuyen?tab=danh-gia',
      },
    ],
  },
  {
    path: '/ho-tro',
    name: 'ho-tro-khach',
    component: () => import('../components/chat/HoTroKhachPage.vue'),
    meta: { congKhai: true, title: 'Hỗ trợ trực tuyến - FootStyle' },
  },
  // Màn hình khách hàng ở quầy (góp ý 25/11): cửa sổ riêng do màn bán hàng mở, chỉ hiển thị (không gọi API)
  {
    path: '/man-hinh-khach',
    name: 'man-hinh-khach',
    component: () => import('../views/ManHinhKhachView.vue'),
    meta: { congKhai: true, title: 'Màn hình khách hàng - FootStyle' },
  },
  // Trang "ngân hàng giả" mở bằng cách quét QR thanh toán giả lập (demo đồ án), không cần đăng nhập
  {
    path: '/thanh-toan-gia-lap',
    name: 'thanh-toan-gia-lap',
    component: () => import('../views/GiaLapNganHangView.vue'),
    meta: { congKhai: true, title: 'Xác nhận chuyển tiền - Demo' },
  },
  // Bán hàng online cho khách (Giao diện chuẩn nhóm)
  {
    path: '/shop',
    component: ClientLayout,
    meta: { congKhai: true },
    children: [
      {
        path: '',
        name: 'shop-home',
        component: () => import('../views/client/HomeView.vue'),
        meta: { congKhai: true, title: 'Trang chủ - FootStyle' },
      },
      {
        path: 'chinh-sach',
        name: 'shop-chinh-sach',
        component: () => import('../views/client/ChinhSachView.vue'),
        meta: { congKhai: true, title: 'Chính sách cửa hàng - FootStyle' },
      },
      {
        path: 'uu-dai',
        name: 'shop-uu-dai',
        component: () => import('../views/client/UuDaiView.vue'),
        meta: { congKhai: true, title: 'Ưu đãi - FootStyle' },
      },
      {
        path: 'san-pham',
        name: 'shop-catalog',
        component: () => import('../views/client/ProductCatalogView.vue'),
        meta: { congKhai: true, title: 'Tất cả sản phẩm - FootStyle' },
      },
      {
        path: 'san-pham/:id(\\d+)',
        name: 'shop-product-detail',
        component: () => import('../views/client/ProductDetailView.vue'),
        meta: { congKhai: true, title: 'Chi tiết sản phẩm - FootStyle' },
      },
      {
        path: 'yeu-thich',
        name: 'shop-yeu-thich',
        component: () => import('../views/client/YeuThichView.vue'),
        meta: { congKhai: true, title: 'Sản phẩm yêu thích - FootStyle' },
      },
      {
        path: 'so-sanh',
        name: 'shop-so-sanh',
        component: () => import('../views/client/SoSanhView.vue'),
        meta: { congKhai: true, title: 'So sánh sản phẩm - FootStyle' },
      },
      {
        path: 'gio-hang',
        name: 'shop-cart',
        component: () => import('../views/client/CartView.vue'),
        meta: { congKhai: true, title: 'Giỏ hàng của bạn' },
      },
      {
        path: 'thanh-toan',
        name: 'shop-checkout',
        component: () => import('../views/client/CheckoutView.vue'),
        meta: { congKhai: true, title: 'Thanh toán đơn hàng' },
      },
      {
        path: 'dat-hang-thanh-cong',
        name: 'shop-order-success',
        component: () => import('../views/client/OrderSuccessView.vue'),
        meta: { congKhai: true, title: 'Đặt hàng thành công' },
      },
      {
        path: 'tra-cuu',
        name: 'shop-order-lookup',
        component: () => import('../views/client/OrderLookupView.vue'),
        meta: { congKhai: true, title: 'Tra cứu đơn hàng' },
      },
      {
        path: 'dang-nhap',
        name: 'shop-dang-nhap',
        component: () => import('../views/client/KhachDangNhapView.vue'),
        meta: { congKhai: true, title: 'Đăng nhập khách hàng - FootStyle' },
      },
      {
        // Gợi ý sản phẩm dạng trắc nghiệm từng bước (góp ý 23/11 Task 3.1), có trên thanh điều hướng
        path: 'goi-y',
        name: 'shop-goi-y',
        component: () => import('../views/client/GoiYSanPhamView.vue'),
        meta: { congKhai: true, title: 'Gợi ý vợt cho bạn - FootStyle' },
      },
      {
        path: 'goi-y-ai',
        name: 'shop-goi-y-ai',
        component: () => import('../views/client/GoiYAiView.vue'),
        meta: { congKhai: true, title: 'Gợi ý AI từ hình ảnh - FootStyle' },
      },
      {
        path: 'tai-khoan',
        name: 'shop-account',
        component: () => import('../views/client/AccountView.vue'),
        meta: { congKhai: true, title: 'Tài khoản cá nhân' },
      },
      {
        path: 'huong-dan',
        name: 'shop-guide',
        component: () => import('../views/client/GuideView.vue'),
        meta: { title: 'Hướng dẫn & Hỗ trợ - FootStyle' },
      },
      {
        path: 'lien-he',
        name: 'shop-contact',
        component: () => import('../views/client/ContactView.vue'),
        meta: { title: 'Liên hệ & Cửa hàng - FootStyle' },
      },
    ],
  },
  {
    path: '/gio-hang',
    redirect: '/shop/gio-hang',
    meta: { congKhai: true },
  },
  {
    path: '/thanh-toan',
    redirect: '/shop/thanh-toan',
    meta: { congKhai: true },
  },
  // Vào ca: trang riêng (không có menu), nhân viên chưa vào ca thì chỉ ở trang này
  {
    path: '/vao-ca',
    name: 'vao-ca',
    component: () => import('../components/giaoCa/VaoCaPage.vue'),
    meta: { title: 'Vào ca làm việc', roles: NV, khongCanVaoCa: true },
  },
  // Trang không cần đăng nhập
  {
    path: '/dang-nhap',
    name: 'dang-nhap',
    component: () => import('../components/auth/DangNhapPage.vue'),
    meta: { congKhai: true, title: 'Đăng nhập hệ thống' },
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: (to) => {
      const auth = useAuth()
      const kv = khuVucTuDuongDan(to?.path || to?.fullPath)
      auth.chonKhuVuc(kv)
      return auth.daDangNhap.value ? auth.trangChu() : '/shop'
    },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

/**
 * Kiểm tra trước khi vào trang (giai đoạn 3):
 *  - trang công khai (đăng nhập, chat của khách): vào thẳng; đã đăng nhập mà mở trang đăng nhập thì chuyển vào trong;
 *  - chưa đăng nhập: về /dang-nhap?quayLai=trang-đang-mở;
 *  - không đủ quyền (vd nhân viên mở /thong-ke): báo lỗi và về trang mở đầu của vai trò.
 */
export async function kiemTraTruyCap(to) {
  const auth = useAuth()
  const duongDan = to.path || to.fullPath || '/'
  const kv = khuVucTuDuongDan(duongDan)
  auth.chonKhuVuc(kv)
  await auth.khoiTao(kv)

  // Khách hàng chưa đăng nhập không được vào xem trang tài khoản cá nhân
  if (duongDan === '/shop/tai-khoan' && !auth.daDangNhap.value) {
    return { path: '/shop/dang-nhap', query: { quayLai: to.fullPath } }
  }

  // Khách đã đăng nhập mà mở lại trang đăng nhập shop thì chuyển về trang tài khoản
  if (to.name === 'shop-dang-nhap' && auth.daDangNhap.value) {
    return duongDanQuayLaiAnToan(to.query.quayLai) || '/shop/tai-khoan'
  }

  if (to.meta?.congKhai || to.matched?.some((record) => record.meta?.congKhai) || duongDan.startsWith('/shop')) {
    if (to.name === 'dang-nhap' && auth.daDangNhap.value) {
      return duongDanQuayLaiAnToan(to.query.quayLai) || auth.trangChu()
    }
    return true
  }
  if (!auth.daDangNhap.value) {
    return { path: '/dang-nhap', query: to.fullPath && to.fullPath !== '/' ? { quayLai: to.fullPath } : {} }
  }
  const roles = to.meta.roles
  if (roles && !roles.includes(auth.vaiTro.value)) {
    useToast().error('Tài khoản của bạn không có quyền vào trang này.')
    return auth.trangChu()
  }
  // Quản lý không vào ca / giao ca
  if (to.name === 'vao-ca' && auth.vaiTro.value === 'quan-ly') return auth.trangChu()
  // Nhân viên chưa vào ca vẫn mở được các trang trong quyền của mình để XEM; thêm / sửa / xóa thì backend chặn bằng mã CHUA_NHAN_CA
  // cho tới khi nhận ca (xem PhanQuyen.canVaoCa).
  return true
}

/**
 * Case khó "chuyển quyền nhân viên": quản lý đổi vai trò của người đang làm việc (vd đang bán tại quầy).
 * Backend đã áp quyền mới ngay (đọc vai trò từ CSDL ở mỗi request); ở đây đổi menu theo vai trò mới, báo cho người dùng
 * và rời trang không còn quyền vào (thành nhân viên mà chưa vào ca thì vẫn ở lại xem, muốn thao tác phải nhận ca). Hóa đơn chờ vẫn giữ nguyên.
 */
export async function apDungVaiTroMoi(vaiTroMoi, trangHienTai, chuyenTrang) {
  const auth = useAuth()
  auth.capNhatVaiTro(vaiTroMoi)
  const toast = useToast()
  if (vaiTroMoi === 'QUAN_LY') toast.success('Tài khoản của bạn vừa được chuyển sang quyền Quản lý.', 'Quyền đã thay đổi')
  else if (vaiTroMoi === 'THU_NGAN') toast.success('Tài khoản của bạn vừa được chuyển sang quyền Thu ngân.', 'Quyền đã thay đổi')
  else toast.error('Tài khoản của bạn vừa được chuyển sang quyền Nhân viên. Các chức năng của quản lý đã bị ẩn.', 'Quyền đã thay đổi')
  const roles = trangHienTai?.meta?.roles
  if (roles && !roles.includes(auth.vaiTro.value)) {
    await chuyenTrang(auth.trangChu())
    return
  }
  if (!trangHienTai) return
  const ketQua = await kiemTraTruyCap(trangHienTai)
  if (ketQua !== true) await chuyenTrang(ketQua)
}

router.beforeEach(kiemTraTruyCap)

/** File của các màn (nạp khi cần) mà vai trò này mở được: khách / chưa đăng nhập chỉ có phần cửa hàng. */
export function manCoTheMo(banGhi, vaiTro) {
  return banGhi
    .filter((r) => typeof r.components?.default === 'function')
    .filter((r) => r.path.startsWith('/shop') || (NV.includes(vaiTro) && (!r.meta?.roles || r.meta.roles.includes(vaiTro))))
    .map((r) => r.components.default)
}

// Trang đầu hiện xong, lúc trình duyệt rảnh thì nạp sẵn từng màn còn lại: lần đầu bấm menu không phải chờ tải file
let vaiTroDaNapTruoc
async function napTruocCacMan() {
  if (typeof requestIdleCallback !== 'function') return
  const vaiTro = useAuth().vaiTro.value
  if (vaiTro === vaiTroDaNapTruoc) return
  vaiTroDaNapTruoc = vaiTro
  for (const nap of manCoTheMo(router.getRoutes(), vaiTro)) {
    await new Promise((xong) => requestIdleCallback(xong, { timeout: 1500 }))
    try {
      await nap()
    } catch {
      // Lỗi mạng tạm thời: lúc bấm vào màn đó router sẽ nạp lại
    }
  }
}
router.afterEach((to) => {
  if (typeof document === 'undefined') return
  if (to.path === '/man-hinh-khach' || to.path === '/thanh-toan-gia-lap') {
    document.title = to.meta?.title || 'FootStyle'
    return
  }
  if (to.path.startsWith('/shop') || to.path === '/ho-tro') {
    document.title = 'FootStyle - Shop'
    return
  }
  document.title = 'FootStyle - Quản trị'
})
router.afterEach(napTruocCacMan)

export default router
