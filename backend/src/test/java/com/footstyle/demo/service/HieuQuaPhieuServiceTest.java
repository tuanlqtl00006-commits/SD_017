package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.footstyle.demo.KhoGia;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.PhieuGiamGia;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.PhieuGiamGiaRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HieuQuaPhieuServiceTest {

    private Object[] daHoi;

    private static PhieuGiamGia phieu(int id) {
        PhieuGiamGia p = new PhieuGiamGia();
        p.setId(id);
        p.setMaPhieu("P" + id);
        return p;
    }

    private final HieuQuaPhieuService service = new HieuQuaPhieuService(
            KhoGia.tao(HoaDonRepository.class, (t, a) -> {
                if (!"donTheoPhieu".equals(t)) return KhoGia.KHONG_CO;
                daHoi = a;
                return List.of(new Object[] {null, 4L, BigDecimal.ZERO, BigDecimal.valueOf(4_030_000), BigDecimal.valueOf(30_000), 2L},
                        new Object[] {2, 2L, BigDecimal.valueOf(200_000), BigDecimal.valueOf(3_060_000), BigDecimal.valueOf(60_000), 1L});
            }),
            KhoGia.tao(PhieuGiamGiaRepository.class, (t, a) -> "findAll".equals(t) ? List.of(phieu(1), phieu(2)) : KhoGia.KHONG_CO)) {
        @Override
        LocalDateTime bayGio() {
            return LocalDateTime.of(2026, 12, 26, 15, 0);
        }
    };

    @Test
    @SuppressWarnings("unchecked")
    void tinhTheoPhieu_khongTinhPhiShip_phieuChuaDungVanHien() {
        Map<String, Object> kq = service.hieuQua(30);
        assertEquals(HoaDon.HOAN_THANH, daHoi[0]);
        assertEquals(LocalDateTime.of(2026, 11, 27, 0, 0), daHoi[1], "30 ngày tính cả hôm nay");
        List<Map<String, Object>> ds = (List<Map<String, Object>>) kq.get("ds");
        assertEquals(List.of("P2", "P1"), ds.stream().map(m -> m.get("ma")).toList());
        assertEquals(3_000_000L, ds.get(0).get("doanhThu"));
        assertEquals(1_500_000L, ds.get(0).get("donTrungBinh"));
        assertEquals(0L, ds.get(1).get("soDon"));
        assertEquals(1_000_000L, ((Map<String, Object>) kq.get("khongPhieu")).get("donTrungBinh"));
        assertEquals(200_000L, ((Map<String, Object>) kq.get("coPhieu")).get("daGiam"));
        assertThrows(ApiException.class, () -> service.hieuQua(0));
    }
}
