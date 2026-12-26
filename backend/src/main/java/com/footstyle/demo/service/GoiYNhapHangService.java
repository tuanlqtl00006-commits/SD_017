package com.footstyle.demo.service;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gợi ý nhập hàng (chỉ quản lý): từ số đã bán gần đây tính mỗi ngày bán bao nhiêu, tồn kho còn đủ bán mấy ngày và nên nhập thêm bao nhiêu.
 * Đây là phép chia trung bình, không phải dự báo: không biết mùa vụ, đợt giảm giá sắp tới hay hàng đang đặt nhà cung cấp.
 * Chỉ đọc, không tạo phiếu nhập và không đổi tồn kho.
 */
@Service
@RequiredArgsConstructor
public class GoiYNhapHangService {

    /** Vợt bán chậm (mỗi mẫu vài cây một tháng) nên xem 90 ngày, xem 30 ngày thì phần lớn mẫu không có lượt bán nào để tính. */
    static final int SO_NGAY_MAC_DINH = 90;
    static final int DU_TRU_MAC_DINH = 30;
    /** Tồn kho chỉ đủ bán chừng này ngày trở xuống thì xếp vào "Cần nhập gấp". */
    static final int NGAY_GAP = 7;

    /** Đơn đã trừ kho và không bị hủy: từ Đã xác nhận tới Hoàn thành. Đơn hủy, hoàn tiền, giao thất bại không tính là bán được. */
    static final List<Integer> TRANG_THAI_DA_BAN = List.of(HoaDon.DA_XAC_NHAN, HoaDon.CHO_LAY_HANG, HoaDon.DANG_GIAO, HoaDon.DA_GIAO, HoaDon.HOAN_THANH);

    private final SanPhamChiTietRepository spctRepo;
    private final HoaDonChiTietRepository chiTietRepo;

    /** Giờ hiện tại (test thay được). */
    LocalDateTime bayGio() {
        return LocalDateTime.now();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> goiY(Integer soNgay, Integer duTru) {
        int n = soNgay == null ? SO_NGAY_MAC_DINH : soNgay;
        int d = duTru == null ? DU_TRU_MAC_DINH : duTru;
        if (n < 7 || n > 365) throw ApiException.badRequest("Số ngày xem sức bán từ 7 đến 365.");
        if (d < 1 || d > 180) throw ApiException.badRequest("Số ngày muốn đủ hàng từ 1 đến 180.");
        LocalDate homNay = bayGio().toLocalDate();
        LocalDateTime tu = homNay.minusDays(n - 1L).atStartOfDay(); // tính cả hôm nay là n ngày

        Map<Integer, Object[]> ban = new HashMap<>();
        for (Object[] r : chiTietRepo.sucBanTheoBienThe(TRANG_THAI_DA_BAN, tu)) ban.put(((Number) r[0]).intValue(), r);

        List<Map<String, Object>> ds = new ArrayList<>();
        for (SanPhamChiTiet c : spctRepo.findAll()) {
            if (!BanHangService.dangBan(c)) continue;
            Object[] r = ban.get(c.getId());
            long daBan = r == null || r[1] == null ? 0 : ((Number) r[1]).longValue();
            int ton = c.getSoLuongTon() == null ? 0 : Math.max(0, c.getSoLuongTon());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("ma", c.getMaSpct());
            m.put("idSanPham", c.getSanPham().getId());
            m.put("tenSanPham", c.getSanPham().getTenSanPham());
            m.put("thuongHieu", c.getSanPham().getThuongHieu() == null ? null : c.getSanPham().getThuongHieu().getTen());
            m.put("phanLoai", BanHangService.phanLoai(c));
            m.put("tonKho", ton);
            m.put("giaBan", c.getGiaBan() == null ? 0 : c.getGiaBan());
            m.put("daBan", daBan);
            m.put("banCuoi", r == null ? null : r[2]);
            // còn đủ bán mấy ngày = tồn / (đã bán / n), làm tròn xuống; không bán được cái nào thì không tính được
            Long conDu = daBan <= 0 ? null : ton * (long) n / daBan;
            long nenNhap = Math.max(0, tronLen(daBan * d, n) - ton);
            m.put("conDuNgay", conDu);
            m.put("nenNhap", nenNhap);
            m.put("nhom", nhom(ton, daBan, conDu, nenNhap));
            ds.add(m);
        }
        // Cái nào hết trước thì lên đầu; không bán được xếp cuối, tồn nhiều trước
        ds.sort(Comparator.comparingLong((Map<String, Object> m) -> m.get("conDuNgay") == null ? Long.MAX_VALUE : (Long) m.get("conDuNgay"))
                .thenComparing(m -> -(Long) m.get("nenNhap"))
                .thenComparing(m -> -(Integer) m.get("tonKho"))
                .thenComparing(m -> (Integer) m.get("id")));
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("soNgay", n);
        kq.put("duTru", d);
        kq.put("tuNgay", tu.toLocalDate());
        kq.put("denNgay", homNay);
        kq.put("ds", ds);
        return kq;
    }

    private static long tronLen(long a, long b) {
        return (a + b - 1) / b;
    }

    /** GAP: đang bán được mà đã hết hoặc sắp hết; NEN_NHAP: không đủ bán tới hạn; DU: đủ; HET: hết hàng, gần đây không bán; KHONG_BAN: còn hàng mà gần đây không bán. */
    static String nhom(int ton, long daBan, Long conDu, long nenNhap) {
        if (daBan <= 0) return ton > 0 ? "KHONG_BAN" : "HET";
        if (conDu <= NGAY_GAP) return "GAP";
        return nenNhap > 0 ? "NEN_NHAP" : "DU";
    }
}
