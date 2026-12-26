import axios from 'axios';
import { baoChuaVaoCa, baoHetPhien, baoVaiTro, layKhuVucHienTai, layToken } from './phien';
import { TAB_ID, TIEU_DE_TAB } from './suKien';

const api = axios.create({
    baseURL: '/api', // Dùng proxy trong vite.config.js để chuyển hướng sang http://localhost:8081/api
    timeout: 20_000, // Tránh treo giao diện vô hạn khi mạng / máy chủ chậm
    headers: {
        'Content-Type': 'application/json',
    }
});

// Gắn token đăng nhập vào mọi request (giai đoạn 3: backend chặn API khi chưa đăng nhập)
api.interceptors.request.use((config) => {
    const khuVuc = layKhuVucHienTai();
    config._khuVucPhien = khuVuc;
    const token = layToken(khuVuc);
    if (token && !config.headers?.Authorization) {
        config.headers = config.headers ?? {};
        config.headers.Authorization = `Bearer ${token}`;
    }
    // Mã tab: backend báo thay đổi kèm mã này để chính tab vừa ghi không tải lại thừa (services/suKien.js)
    config.headers = config.headers ?? {};
    config.headers[TIEU_DE_TAB] = TAB_ID;
    return config;
});

// Mã lỗi 401 của backend nghĩa là phải đăng nhập lại (thiếu / sai / hết hạn token, tài khoản bị ngừng, vừa đổi mật khẩu)
const MA_HET_PHIEN = ['CHUA_DANG_NHAP', 'HET_PHIEN', 'TOKEN_KHONG_HOP_LE'];

// Lỗi từ backend có dạng { message: "...", loiTheoTruong?: { tenO: "câu báo lỗi" }, code?, chiTiet? }:
//  - error.message      : câu tiếng Việt của backend (để các trang chỉ cần toast.error(e.message)); mất kết nối thì báo riêng cho dễ hiểu.
//  - error.status       : mã HTTP (400, 409, 422...) hoặc null khi không kết nối được máy chủ.
//  - error.loiTheoTruong: lỗi theo TỪNG Ô của form (gắn xuống dưới đúng ô nhập), null nếu backend không trả.
//  - error.code / error.chiTiet: mã lỗi nghiệp vụ và dữ liệu kèm theo (vd FILE_KHONG_HOP_LE + danh sách dòng sai khi nhập Excel).
api.interceptors.response.use(
    (response) => {
        baoVaiTro(response.headers?.['x-vai-tro']);
        const method = response.config?.method?.toLowerCase();
        const url = response.config?.url || '';
        if (
            typeof window !== 'undefined' &&
            /^(post|put|patch|delete)$/.test(method) &&
            !url.includes('/tinh-tien') &&
            !url.includes('/chuyen-khoan') &&
            !url.includes('/chat') &&
            !url.includes('/yeu-thich') &&
            !url.includes('/ho-tro')
        ) {
            window.dispatchEvent(new CustomEvent('footstyle:du-lieu-doi', { detail: { method, url } }));
        }
        return response;
    },
    (error) => {
        baoVaiTro(error.response?.headers?.['x-vai-tro']); // bị chặn 403 / 409 vì vừa bị đổi quyền cũng phải cập nhật
        const data = error.response?.data;
        if (data?.message) {
            error.message = data.message;
        } else if (!error.response || error.response.status === 502 || error.response.status === 504) {
            error.message = 'Không kết nối được máy chủ. Hãy kiểm tra backend (cổng 8081) đã chạy chưa.';
        }
        error.status = error.response?.status ?? null;
        error.code = data?.code ?? null;
        error.loiTheoTruong = data?.loiTheoTruong && typeof data.loiTheoTruong === 'object' ? data.loiTheoTruong : null;
        error.chiTiet = data?.chiTiet ?? null;
        // Hết phiên: chỉ báo khi người dùng đang có token đăng nhập mà bị 401 (khách vãng lai chưa đăng nhập thì không gọi dangXuat làm mất giỏ hàng)
        const reqUrl = String(error.config?.url ?? '');
        const khuVuc = error.config?._khuVucPhien || layKhuVucHienTai();
        if (
            error.status === 401 &&
            MA_HET_PHIEN.includes(error.code) &&
            layToken(khuVuc) &&
            !reqUrl.includes('/auth/dang-nhap') &&
            !reqUrl.includes('/auth/khach-hang/dang-nhap')
        ) {
            baoHetPhien(error.message, khuVuc);
        }
        if (error.status === 409 && error.code === 'CHUA_NHAN_CA') baoChuaVaoCa();
        return Promise.reject(error);
    }
);

export default api;
