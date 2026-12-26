package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.SanPham;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Gợi ý nhập hàng: chia trung bình số đã bán, không gợi ý nhập hàng không bán được. Kho dữ liệu giả trong bộ nhớ. */
class GoiYNhapHangServiceTest {

    private final List<SanPhamChiTiet> kho = new ArrayList<>();
    private final List<Object[]> ban = new ArrayList<>();
    private Collection<?> trangThaiDaHoi;
    private LocalDateTime tuDaHoi;

    private final GoiYNhapHangService service = new GoiYNhapHangService(
            (SanPhamChiTietRepository) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {SanPhamChiTietRepository.class},
                    (p, m, a) -> {
                        if (m.getName().equals("findAll")) return kho;
                        throw new UnsupportedOperationException(m.getName());
                    }),
            (HoaDonChiTietRepository) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {HoaDonChiTietRepository.class},
                    (p, m, a) -> {
                        if (!m.getName().equals("sucBanTheoBienThe")) throw new UnsupportedOperationException(m.getName());
                        trangThaiDaHoi = (Collection<?>) a[0];
                        tuDaHoi = (LocalDateTime) a[1];
                        return ban;
                    })) {
        @Override
        LocalDateTime bayGio() {
            return LocalDateTime.of(2026, 12, 26, 15, 0);
        }
    };

    private SanPhamChiTiet them(int id, Integer ton, long daBan) {
        SanPham sp = new SanPham();
        sp.setId(id);
        sp.setTenSanPham("Vợt " + id);
        sp.setTrangThai(1);
        SanPhamChiTiet c = new SanPhamChiTiet();
        c.setId(id);
        c.setMaSpct("SPCT" + id);
        c.setSanPham(sp);
        c.setSoLuongTon(ton);
        c.setTrangThai(SanPhamChiTiet.HOAT_DONG);
        kho.add(c);
        if (daBan >= 0) ban.add(new Object[] {id, daBan, LocalDateTime.of(2026, 12, 1, 9, 0)});
        return c;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> ds(Map<String, Object> kq) {
        return (List<Map<String, Object>>) kq.get("ds");
    }

    private Map<String, Object> cua(Map<String, Object> kq, int id) {
        return ds(kq).stream().filter(m -> m.get("id").equals(id)).findFirst().orElseThrow();
    }

    @Test
    void tinhSoNgayConDuVaSoNenNhap() {
        them(1, 2, 10);   // 10 cái / 30 ngày, còn 2: đủ 6 ngày -> gấp, cần 10 cho 30 ngày tới -> nhập 8
        them(2, 5, 10);   // đủ 15 ngày -> nên nhập 5
        them(3, 50, 10);  // đủ 150 ngày
        them(4, 9, 0);    // từng bán, 30 ngày qua không bán
        them(5, 0, -1);   // hết hàng, chưa bán bao giờ
        them(6, null, 1); // tồn để trống coi như 0
        Map<String, Object> kq = service.goiY(30, 30);
        assertEquals(6L, cua(kq, 1).get("conDuNgay"));
        assertEquals(8L, cua(kq, 1).get("nenNhap"));
        assertEquals("GAP", cua(kq, 1).get("nhom"));
        assertEquals(5L, cua(kq, 2).get("nenNhap"));
        assertEquals("NEN_NHAP", cua(kq, 2).get("nhom"));
        assertEquals(0L, cua(kq, 3).get("nenNhap"));
        assertEquals("DU", cua(kq, 3).get("nhom"));
        assertNull(cua(kq, 4).get("conDuNgay"));
        assertEquals(0L, cua(kq, 4).get("nenNhap"), "không bán được thì không gợi ý nhập");
        assertEquals("KHONG_BAN", cua(kq, 4).get("nhom"));
        assertEquals("HET", cua(kq, 5).get("nhom"));
        assertEquals("GAP", cua(kq, 6).get("nhom"));
        assertEquals(List.of(6, 1, 2, 3, 4, 5), ds(kq).stream().map(m -> m.get("id")).toList());
        assertEquals(LocalDateTime.of(2026, 11, 27, 0, 0), tuDaHoi, "30 ngày tính cả hôm nay");
    }

    @Test
    void duTruDaiHonThiNhapNhieuHonVaLamTronLen() {
        them(1, 0, 1);
        assertEquals(1L, cua(service.goiY(30, 10), 1).get("nenNhap"));
        assertEquals(3L, cua(service.goiY(30, 61), 1).get("nenNhap"));
    }

    @Test
    void khongTinhHangNgungBanVaDonHuyHoanTien() {
        them(1, 5, 1).setTrangThai(0);
        them(2, 5, 1).getSanPham().setTrangThai(0);
        Map<String, Object> kq = service.goiY(null, null);
        assertEquals(List.of(), ds(kq));
        assertEquals(90, kq.get("soNgay"));
        assertEquals(30, kq.get("duTru"));
        assertFalse(trangThaiDaHoi.contains(HoaDon.DA_HUY));
        assertFalse(trangThaiDaHoi.contains(HoaDon.HOAN_TIEN));
        assertFalse(trangThaiDaHoi.contains(HoaDon.CHO_XAC_NHAN));
        assertFalse(trangThaiDaHoi.contains(HoaDon.GIAO_THAT_BAI));
    }

    @Test
    void soNgaySaiThiBaoLoi() {
        for (int sai : new int[] {0, 6, 366}) assertThrows(ApiException.class, () -> service.goiY(sai, 30));
        for (int sai : new int[] {0, -1, 181}) assertThrows(ApiException.class, () -> service.goiY(30, sai));
    }
}
