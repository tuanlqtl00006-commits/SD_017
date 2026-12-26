package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.footstyle.demo.KhoGia;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.KhachHangRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Khách lâu chưa mua, kho dữ liệu giả trong bộ nhớ. */
class KhachLauChuaMuaServiceTest {

    private static final LocalDateTime NAY = LocalDateTime.of(2026, 12, 26, 15, 0);
    private final List<KhachHang> khachs = new ArrayList<>();
    private final List<HoaDon> dons = new ArrayList<>();

    private final KhachLauChuaMuaService service = new KhachLauChuaMuaService(
            KhoGia.tao(HoaDonRepository.class, (t, a) -> switch (t) {
                case "khachCoDonTu" -> dons.stream().filter(h -> ((Collection<?>) a[0]).contains(h.getTrangThai()) && !h.getNgayTao().isBefore((LocalDateTime) a[1]))
                        .map(h -> h.getKhachHang().getId()).distinct().toList();
                case "thongKeMuaHangTheoKhach" -> khachs.stream().filter(k -> !cua(k, a[0]).isEmpty())
                        .map(k -> new Object[] {k.getId(), (long) cua(k, a[0]).size(), cua(k, a[0]).stream().map(HoaDon::getNgayTao).max(LocalDateTime::compareTo).orElseThrow()}).toList();
                case "chiTieuTheoKhach" -> khachs.stream().filter(k -> !cua(k, a[0]).isEmpty())
                        .map(k -> new Object[] {k.getId(), (long) cua(k, a[0]).size(), cua(k, a[0]).stream().map(HoaDon::getThanhTien).reduce(BigDecimal.ZERO, BigDecimal::add), BigDecimal.valueOf(30_000)}).toList();
                default -> KhoGia.KHONG_CO;
            }),
            KhoGia.tao(KhachHangRepository.class, (t, a) -> "findByTrangThaiOrderByHoTenAsc".equals(t)
                    ? khachs.stream().filter(k -> k.getTrangThai().equals(a[0])).toList() : KhoGia.KHONG_CO)) {
        @Override
        LocalDateTime bayGio() {
            return NAY;
        }
    };

    private List<HoaDon> cua(KhachHang k, Object tt) {
        return dons.stream().filter(h -> h.getKhachHang() == k && h.getTrangThai().equals(tt)).toList();
    }

    private KhachHang khach(int id, int trangThai) {
        KhachHang k = new KhachHang();
        k.setId(id);
        k.setHoTen("Khách " + id);
        k.setTrangThai(trangThai);
        khachs.add(k);
        return k;
    }

    private void don(KhachHang k, int trangThai, int cachNgay, long tien) {
        HoaDon h = new HoaDon();
        h.setKhachHang(k);
        h.setTrangThai(trangThai);
        h.setNgayTao(NAY.minusDays(cachNgay));
        h.setThanhTien(BigDecimal.valueOf(tien));
        dons.add(h);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> ds(Integer soNgay) {
        return (List<Map<String, Object>>) service.danhSach(soNgay).get("ds");
    }

    @Test
    void chiLayKhachTungMua_khongConDonMoi_chiNhieuLenDau() {
        don(khach(1, 1), HoaDon.HOAN_THANH, 100, 1_030_000);
        KhachHang nhieu = khach(2, 1);
        don(nhieu, HoaDon.HOAN_THANH, 200, 3_000_000);
        don(nhieu, HoaDon.HOAN_THANH, 120, 2_030_000);
        don(nhieu, HoaDon.DA_HUY, 3, 9_000_000); // đơn hủy không tính là mới mua
        don(khach(3, 1), HoaDon.HOAN_THANH, 10, 500_000);
        KhachHang dangGiao = khach(4, 1);
        don(dangGiao, HoaDon.HOAN_THANH, 150, 500_000);
        don(dangGiao, HoaDon.DANG_GIAO, 2, 500_000);
        khach(5, 1); // chưa mua lần nào
        don(khach(6, 0), HoaDon.HOAN_THANH, 300, 500_000); // đã khóa
        List<Map<String, Object>> ds = ds(null);
        assertEquals(List.of(2, 1), ds.stream().map(m -> m.get("id")).toList());
        assertEquals(5_000_000L, ds.get(0).get("chiTieu"), "không tính phí vận chuyển");
        assertEquals(2L, ds.get(0).get("soDon"));
        assertEquals(120L, ds.get(0).get("soNgay"));
    }

    @Test
    void dungMocNgay_vaChanSoNgaySai() {
        don(khach(1, 1), HoaDon.HOAN_THANH, 90, 500_000);
        assertEquals(1, ds(90).size(), "đủ đúng 90 ngày");
        assertEquals(0, ds(91).size());
        assertThrows(ApiException.class, () -> service.danhSach(6));
        assertThrows(ApiException.class, () -> service.danhSach(1096));
        assertFalse(KhachLauChuaMuaService.DON_CON_HIEU_LUC.contains(HoaDon.HOAN_TIEN));
    }
}
