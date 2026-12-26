package com.footstyle.demo.service;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.PhieuGiamGia;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.PhieuGiamGiaRepository;
import java.math.BigDecimal;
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
 * Hiệu quả phiếu giảm giá (chỉ quản lý): từng phiếu mang về bao nhiêu đơn Hoàn thành, thu bao nhiêu, đã giảm bao nhiêu.
 * Doanh thu = thành tiền - phí vận chuyển. Chỉ đếm số thật trên hóa đơn, không suy ra "nhờ phiếu mà khách mua".
 */
@Service
@RequiredArgsConstructor
public class HieuQuaPhieuService {

    private static final LocalDateTime TU_DAU = LocalDateTime.of(2000, 1, 1, 0, 0);

    private final HoaDonRepository hoaDonRepo;
    private final PhieuGiamGiaRepository phieuRepo;

    /** Giờ hiện tại (test thay được). */
    LocalDateTime bayGio() {
        return LocalDateTime.now();
    }

    /** soNgay: chỉ tính đơn tạo trong số ngày gần nhất (tính cả hôm nay); null = mọi đơn. */
    @Transactional(readOnly = true)
    public Map<String, Object> hieuQua(Integer soNgay) {
        if (soNgay != null && (soNgay < 1 || soNgay > 3650)) throw ApiException.badRequest("Số ngày từ 1 đến 3650.");
        LocalDateTime tu = soNgay == null ? TU_DAU : bayGio().toLocalDate().minusDays(soNgay - 1L).atStartOfDay();
        Map<Integer, Object[]> theoPhieu = new HashMap<>(); // khóa null: đơn không dùng phiếu
        for (Object[] r : hoaDonRepo.donTheoPhieu(HoaDon.HOAN_THANH, tu)) {
            theoPhieu.put(r[0] == null ? null : ((Number) r[0]).intValue(), r);
        }
        List<Map<String, Object>> ds = new ArrayList<>();
        long don = 0;
        long thu = 0;
        long giam = 0;
        for (PhieuGiamGia p : phieuRepo.findAll()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("ma", p.getMaPhieu());
            m.put("ten", p.getTenPhieu());
            m.put("caNhan", Integer.valueOf(PhieuGiamGia.DOI_TUONG_KHACH_CU_THE).equals(p.getDoiTuongApDung()));
            m.put("soLuong", p.getSoLuong());
            m.put("ngayKetThuc", p.getNgayKetThuc());
            ghiSo(m, theoPhieu.get(p.getId()));
            don += (Long) m.get("soDon");
            thu += (Long) m.get("doanhThu");
            giam += (Long) m.get("daGiam");
            ds.add(m);
        }
        ds.sort(Comparator.comparingLong((Map<String, Object> m) -> -(Long) m.get("doanhThu")).thenComparing(m -> -(Integer) m.get("id")));
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("soNgay", soNgay);
        kq.put("coPhieu", tong(don, thu, giam));
        Object[] k = theoPhieu.get(null);
        kq.put("khongPhieu", tong(k == null ? 0 : ((Number) k[1]).longValue(), k == null ? 0 : so(k[3]).subtract(so(k[4])).longValue(), 0));
        kq.put("ds", ds);
        return kq;
    }

    private static void ghiSo(Map<String, Object> m, Object[] r) {
        long don = r == null ? 0 : ((Number) r[1]).longValue();
        long thu = r == null ? 0 : so(r[3]).subtract(so(r[4])).longValue();
        m.put("soDon", don);
        m.put("soKhach", r == null ? 0L : ((Number) r[5]).longValue());
        m.put("daGiam", r == null ? 0L : so(r[2]).longValue());
        m.put("doanhThu", thu);
        m.put("donTrungBinh", don == 0 ? 0 : thu / don);
    }

    private static Map<String, Object> tong(long don, long thu, long giam) {
        return Map.of("soDon", don, "doanhThu", thu, "daGiam", giam, "donTrungBinh", don == 0 ? 0 : thu / don);
    }

    private static BigDecimal so(Object o) {
        return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString());
    }
}
