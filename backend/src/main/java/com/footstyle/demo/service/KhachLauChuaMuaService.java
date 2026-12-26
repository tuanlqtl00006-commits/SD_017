package com.footstyle.demo.service;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.KhachHangRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Khách lâu chưa mua (chỉ quản lý): khách đang hoạt động, từng có đơn Hoàn thành, nhưng đã N ngày không có đơn mới.
 * Khách đang có đơn chờ xử lý / đang giao trong N ngày đó thì không tính là lâu chưa mua. Chỉ đọc, không gửi gì cho khách.
 */
@Service
@RequiredArgsConstructor
public class KhachLauChuaMuaService {

    static final int SO_NGAY_MAC_DINH = 90;
    /** Đơn còn hiệu lực: mọi trạng thái trừ Đã hủy, Hoàn tiền, Giao hàng thất bại. */
    static final List<Integer> DON_CON_HIEU_LUC = List.of(HoaDon.CHO_XAC_NHAN, HoaDon.DA_XAC_NHAN, HoaDon.CHO_LAY_HANG,
            HoaDon.DANG_GIAO, HoaDon.DA_GIAO, HoaDon.HOAN_THANH);

    private final HoaDonRepository hoaDonRepo;
    private final KhachHangRepository khachRepo;

    /** Giờ hiện tại (test thay được). */
    LocalDateTime bayGio() {
        return LocalDateTime.now();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> danhSach(Integer soNgay) {
        int n = soNgay == null ? SO_NGAY_MAC_DINH : soNgay;
        if (n < 7 || n > 1095) throw ApiException.badRequest("Số ngày chưa mua lại từ 7 đến 1095.");
        LocalDate homNay = bayGio().toLocalDate();
        // Mua đúng N ngày trước thì đã đủ N ngày chưa mua lại, nên chỉ bỏ các khách có đơn SAU ngày đó
        Set<Integer> vanMua = new HashSet<>(hoaDonRepo.khachCoDonTu(DON_CON_HIEU_LUC, homNay.minusDays(n - 1L).atStartOfDay()));
        Map<Integer, LocalDateTime> cuoi = new HashMap<>();
        for (Object[] r : hoaDonRepo.thongKeMuaHangTheoKhach(HoaDon.HOAN_THANH)) {
            if (r[2] != null) cuoi.put(((Number) r[0]).intValue(), (LocalDateTime) r[2]);
        }
        Map<Integer, Object[]> chi = new HashMap<>();
        for (Object[] r : hoaDonRepo.chiTieuTheoKhach(HoaDon.HOAN_THANH)) chi.put(((Number) r[0]).intValue(), r);

        List<Map<String, Object>> ds = new ArrayList<>();
        for (KhachHang k : khachRepo.findByTrangThaiOrderByHoTenAsc(1)) {
            LocalDateTime lan = cuoi.get(k.getId());
            if (lan == null || vanMua.contains(k.getId())) continue;
            Object[] c = chi.get(k.getId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", k.getId());
            m.put("ma", k.getMaKhachHang());
            m.put("hoTen", k.getHoTen());
            m.put("sdt", k.getSdt());
            m.put("email", k.getEmail());
            m.put("soDon", c == null ? 0 : ((Number) c[1]).longValue());
            m.put("chiTieu", c == null ? 0L : so(c[2]).subtract(so(c[3])).longValue()); // không tính phí vận chuyển, như xét hạng
            m.put("muaCuoi", lan);
            m.put("soNgay", ChronoUnit.DAYS.between(lan.toLocalDate(), homNay));
            ds.add(m);
        }
        // Khách chi nhiều lên đầu: đáng liên hệ lại trước
        ds.sort(Comparator.comparingLong((Map<String, Object> m) -> -(Long) m.get("chiTieu")).thenComparing(m -> (Integer) m.get("id")));
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("soNgay", n);
        kq.put("denNgay", homNay);
        kq.put("ds", ds);
        return kq;
    }

    private static BigDecimal so(Object o) {
        return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString());
    }
}
