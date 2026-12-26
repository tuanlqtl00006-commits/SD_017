package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.entity.PhieuGiamGia;
import com.footstyle.demo.entity.PhieuGiamGiaKhachHang;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.KhachHangRepository;
import com.footstyle.demo.repository.PhieuGiamGiaKhachHangRepository;
import com.footstyle.demo.repository.PhieuGiamGiaRepository;
import com.footstyle.demo.service.CaiDatHangThanhVien.CaiDat;
import com.footstyle.demo.service.CaiDatHangThanhVien.HangRequest;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Hạng thành viên: xét hạng từ đơn hoàn thành, tặng phiếu ưu đãi không trùng, kiểm tra cài đặt. Kho dữ liệu giả trong bộ nhớ. */
class HangThanhVienServiceTest {

    private final List<KhachHang> khach = new ArrayList<>();
    private final List<PhieuGiamGia> phieus = new ArrayList<>();
    private final List<PhieuGiamGiaKhachHang> lienKets = new ArrayList<>();
    /** { idKhach, số đơn, tổng thành tiền, tổng phí ship } của đơn Hoàn thành. */
    private final List<Object[]> mua = new ArrayList<>();
    /** Như trên, chỉ đơn trong 12 tháng gần nhất. */
    private final List<Object[]> mua12Thang = new ArrayList<>();
    private LocalDateTime tuDaHoi;
    private Integer trangThaiDaHoi;
    private LocalDateTime gio = LocalDateTime.now();
    private CaiDatHangThanhVien caiDat = CaiDatHangThanhVien.trongBoNho(CaiDatHangThanhVien.MAC_DINH);
    private HangThanhVienService service;

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, BiFunction<String, Object[], Object> xuLy) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (p, m, a) -> xuLy.apply(m.getName(), a == null ? new Object[0] : a));
    }

    @BeforeEach
    void dung() {
        for (int i = 1; i <= 5; i++) {
            KhachHang k = new KhachHang();
            k.setId(i);
            k.setMaKhachHang("KH" + i);
            k.setHoTen("Khách " + i);
            k.setTrangThai(1);
            khach.add(k);
        }
        HoaDonRepository hoaDonRepo = proxy(HoaDonRepository.class, (ten, a) -> switch (ten) {
            case "chiTieuTheoKhach" -> {
                trangThaiDaHoi = (Integer) a[0];
                yield mua;
            }
            case "chiTieuTheoKhachTu" -> {
                tuDaHoi = (LocalDateTime) a[1];
                yield mua12Thang;
            }
            case "thongKeMuaHangTheoKhach" -> List.of();
            default -> throw new UnsupportedOperationException(ten);
        });
        KhachHangRepository khachRepo = proxy(KhachHangRepository.class, (ten, a) -> switch (ten) {
            case "findByTrangThaiOrderByHoTenAsc" -> khach.stream().filter(k -> a[0].equals(k.getTrangThai())).toList();
            case "findAllById" -> {
                List<Object> ids = new ArrayList<>();
                ((Iterable<?>) a[0]).forEach(ids::add);
                yield khach.stream().filter(k -> ids.contains(k.getId())).toList();
            }
            case "findById", "khoaTheoId" -> khach.stream().filter(k -> k.getId().equals(a[0])).findFirst();
            default -> throw new UnsupportedOperationException(ten);
        });
        PhieuGiamGiaRepository phieuRepo = proxy(PhieuGiamGiaRepository.class, (ten, a) -> switch (ten) {
            case "existsByMaPhieuIgnoreCase" -> phieus.stream().anyMatch(p -> p.getMaPhieu().equalsIgnoreCase((String) a[0]));
            case "findByMaPhieuStartingWith" -> phieus.stream().filter(p -> p.getMaPhieu().startsWith((String) a[0])).toList();
            case "save" -> {
                PhieuGiamGia p = (PhieuGiamGia) a[0];
                if (p.getId() == null) {
                    p.setId(phieus.size() + 1);
                    phieus.add(p);
                }
                yield p;
            }
            default -> throw new UnsupportedOperationException(ten);
        });
        PhieuGiamGiaKhachHangRepository lkRepo = proxy(PhieuGiamGiaKhachHangRepository.class, (ten, a) -> switch (ten) {
            case "findByIdPhieuGiamGia" -> lienKets.stream().filter(l -> l.getIdPhieuGiamGia().equals(a[0])).toList();
            case "save" -> {
                lienKets.add((PhieuGiamGiaKhachHang) a[0]);
                yield a[0];
            }
            default -> throw new UnsupportedOperationException(ten);
        });
        PhieuGiamGiaService phieuService = new PhieuGiamGiaService(phieuRepo, lkRepo, khachRepo, hoaDonRepo,
                new PhieuGiamGiaServiceTest.MailGhiNho());
        service = new HangThanhVienService(caiDat, hoaDonRepo, khachRepo, phieuRepo, lkRepo, phieuService) {
            @Override
            LocalDateTime bayGio() {
                return gio;
            }
        };
    }

    private void mua(int idKhach, long soDon, long thanhTien, long phiShip) {
        mua.removeIf(r -> r[0].equals(idKhach));
        mua.add(new Object[] {idKhach, soDon, BigDecimal.valueOf(thanhTien), BigDecimal.valueOf(phiShip)});
    }

    private List<Integer> khachCuaPhieu(String ma) {
        Integer id = phieus.stream().filter(p -> p.getMaPhieu().equals(ma)).findFirst().orElseThrow().getId();
        return lienKets.stream().filter(l -> l.getIdPhieuGiamGia().equals(id)).map(PhieuGiamGiaKhachHang::getIdKhachHang).toList();
    }

    private String thang() {
        return gio.format(java.time.format.DateTimeFormatter.ofPattern("yyMM"));
    }

    /* ---------- Xét hạng ---------- */

    @Test
    void xetHangTheoDonHoanThanhKhongTinhPhiShip() {
        mua(1, 2, 5_025_000, 25_000); // đúng 5 triệu tiền hàng -> vừa đủ Bạc
        mua(2, 1, 5_024_999, 25_000); // thiếu 1 đồng
        Map<String, Object> a = service.cuaKhach(1);
        assertEquals(HoaDon.HOAN_THANH, trangThaiDaHoi);
        assertEquals("BAC", a.get("maHang"));
        assertEquals(5_000_000L, a.get("chiTieu"));
        assertEquals(500L, a.get("diem"));
        assertEquals(10_000_000L, ((Map<?, ?>) a.get("tiepTheo")).get("conThieu"));
        Map<String, Object> b = service.cuaKhach(2);
        assertEquals("THANH_VIEN", b.get("maHang"));
        assertEquals(499L, b.get("diem"));
        assertEquals(1L, ((Map<?, ?>) b.get("tiepTheo")).get("conThieu"));
    }

    @Test
    void khachChuaMuaVaKhachHangCaoNhat() {
        Map<String, Object> chua = service.cuaKhach(5);
        assertEquals("Thành viên", chua.get("tenHang"));
        assertEquals(0L, chua.get("diem"));
        mua(3, 9, 99_000_000, 0);
        Map<String, Object> cao = service.cuaKhach(3);
        assertEquals("Kim cương", cao.get("tenHang"));
        assertNull(cao.get("tiepTheo"));
    }

    @Test
    void phiShipTrongTongConTrongThiKhongLoi() {
        mua.add(new Object[] {1, 1L, BigDecimal.valueOf(6_000_000), null});
        assertEquals("BAC", service.cuaKhach(1).get("maHang"));
    }

    @Test
    void tatHangThiKhongTraHangNao() {
        mua(1, 1, 50_000_000, 0);
        caiDat.luu(false, 30, macDinhGui());
        assertEquals(Map.of("bat", false), service.cuaKhach(1));
        assertEquals(List.of(), service.tatCa().get("khach"));
        assertEquals(409, assertThrows(ApiException.class, service::tangPhieu).getStatus().value());
    }

    /* ---------- Tặng phiếu ---------- */

    @Test
    void tangPhieuMoiHangMotPhieuVaKhongTangTrung() {
        mua(1, 1, 6_000_000, 0);
        mua(2, 1, 7_000_000, 0);
        mua(3, 1, 40_000_000, 0);
        khach.get(1).setTrangThai(0); // khách 2 ngừng hoạt động: không tặng
        Map<String, Object> kq = service.tangPhieu();
        assertEquals(2, kq.get("tongKhach"));
        assertEquals(List.of(1), khachCuaPhieu("HVBAC" + thang()));
        assertEquals(List.of(3), khachCuaPhieu("HVKIMCUONG" + thang()));
        PhieuGiamGia bac = phieus.get(0);
        assertEquals(3L, bac.getGiaTriGiam());
        assertEquals(100_000L, bac.getGiamToiDa());
        assertEquals(PhieuGiamGia.DOI_TUONG_KHACH_CU_THE, bac.getDoiTuongApDung());
        assertEquals(gio.plusDays(30).toLocalDate(), bac.getNgayKetThuc().toLocalDate());
        assertEquals(409, assertThrows(ApiException.class, service::tangPhieu).getStatus().value());
        assertEquals(2, phieus.size());
    }

    @Test
    void trongThangLenHangThiNhanThemPhieuHangMoiConTutHangThiKhong() {
        mua(1, 1, 6_000_000, 0);
        mua(3, 1, 40_000_000, 0);
        service.tangPhieu();
        mua(1, 2, 16_000_000, 0); // Bạc -> Vàng
        mua(3, 1, 6_000_000, 0);  // hoàn tiền: Kim cương -> Bạc, tháng này đã nhận phiếu hạng cao hơn
        mua(4, 1, 5_500_000, 0);  // khách mới đạt Bạc
        service.tangPhieu();
        assertEquals(List.of(1), khachCuaPhieu("HVVANG" + thang()));
        assertEquals(List.of(4), khachCuaPhieu("HVBAC" + thang() + "L2"));
        assertEquals(4, phieus.size());
    }

    @Test
    void phieuThangTruocKhongChanThangNay() {
        mua(1, 1, 6_000_000, 0);
        PhieuGiamGia cu = new PhieuGiamGia();
        cu.setId(1);
        cu.setMaPhieu("HVBAC" + gio.minusMonths(1).format(java.time.format.DateTimeFormatter.ofPattern("yyMM")));
        phieus.add(cu);
        PhieuGiamGiaKhachHang l = new PhieuGiamGiaKhachHang();
        l.setIdPhieuGiamGia(1);
        l.setIdKhachHang(1);
        lienKets.add(l);
        assertEquals(1, service.tangPhieu().get("tongKhach"));
    }

    @Test
    void xemCaiDatDemKhachVaKhachChuaNhan() {
        mua(1, 1, 6_000_000, 0);
        mua(2, 1, 6_000_000, 0);
        service.tangPhieu();
        mua(4, 1, 6_000_000, 0);
        Map<?, ?> bac = (Map<?, ?>) ((List<?>) service.xemCaiDat().get("hang")).get(0);
        assertEquals(3, bac.get("soKhach"));
        assertEquals(1, bac.get("chuaNhan"));
    }

    /* ---------- Xét hạng 12 tháng ---------- */

    @Test
    void xet12ThangThiLauKhongMuaTutHangNhungDiemVanConDu() {
        mua(1, 3, 32_000_000, 0);
        mua(2, 1, 20_000_000, 0); // 12 tháng qua không mua gì
        mua12Thang.add(new Object[] {1, 1L, BigDecimal.valueOf(6_020_000), BigDecimal.valueOf(20_000)});
        assertEquals("KIMCUONG", service.cuaKhach(1).get("maHang"), "mặc định tính từ trước tới nay");
        caiDat.luu(true, 30, macDinhGui(), null, true, null);
        Map<String, Object> a = service.cuaKhach(1);
        assertEquals("BAC", a.get("maHang"));
        assertEquals(6_000_000L, a.get("chiTieu"));
        assertEquals(1, a.get("tongDon"));
        assertEquals(3_200L, a.get("diem"), "điểm tích lũy không mất theo thời gian");
        assertEquals(gio.minusMonths(12), tuDaHoi);
        assertEquals("THANH_VIEN", service.cuaKhach(2).get("maHang"));
        assertEquals(1, service.tangPhieu().get("tongKhach"), "phiếu tháng cũng theo hạng 12 tháng");
        assertEquals(List.of(1), khachCuaPhieu("HVBAC" + thang()));
    }

    /* ---------- Đổi điểm ---------- */

    private static Map<?, ?> doiDiem(Map<String, Object> kq) {
        return (Map<?, ?>) kq.get("doiDiem");
    }

    @Test
    void doiDiemTaoPhieuCaNhanVaTruDiem() {
        mua(1, 2, 12_000_000, 0); // 1.200 điểm
        mua(2, 1, 12_000_000, 0);
        assertEquals(1_200L, doiDiem(service.cuaKhach(1)).get("diemConLai"));
        Map<String, Object> kq = service.doiDiem(1, 500);
        assertEquals("DIEM500K1N1", kq.get("maPhieu"));
        assertEquals(700L, doiDiem(kq).get("diemConLai"));
        assertEquals(500L, doiDiem(kq).get("diemDaDoi"));
        assertEquals(1_200L, kq.get("diem"), "đổi điểm không làm tụt hạng / điểm tích lũy");
        PhieuGiamGia p = phieus.get(0);
        assertEquals(PhieuGiamGia.LOAI_SO_TIEN, p.getLoaiGiam());
        assertEquals(50_000L, p.getGiaTriGiam());
        assertEquals(500_000L, p.getGiaTriDonHangToiThieu());
        assertEquals(PhieuGiamGia.DOI_TUONG_KHACH_CU_THE, p.getDoiTuongApDung());
        assertEquals(List.of(1), khachCuaPhieu("DIEM500K1N1"));
        assertEquals("DIEM500K1N2", service.doiDiem(1, 500).get("maPhieu"));
        ApiException e = assertThrows(ApiException.class, () -> service.doiDiem(1, 500));
        assertEquals(409, e.getStatus().value());
        assertTrue(e.getMessage().contains("còn 200 điểm"), e.getMessage());
        assertEquals(1_200L, doiDiem(service.cuaKhach(2)).get("diemConLai"), "điểm của khách khác không đổi");
    }

    @Test
    void diemDaDoiKhongNhamKhachCoIdGiongPhanDau() {
        KhachHang k = new KhachHang();
        k.setId(12);
        k.setMaKhachHang("KH12");
        k.setHoTen("Khách 12");
        k.setTrangThai(1);
        khach.add(k);
        mua(1, 1, 10_000_000, 0);
        mua(12, 1, 10_000_000, 0);
        service.doiDiem(12, 1000);
        assertEquals(1_000L, doiDiem(service.cuaKhach(1)).get("diemConLai"));
        assertEquals(0L, doiDiem(service.cuaKhach(12)).get("diemConLai"));
    }

    @Test
    void donHoanTienSauKhiDoiThiDiemConLaiKhongAm() {
        mua(1, 1, 10_000_000, 0);
        service.doiDiem(1, 1000);
        mua(1, 1, 3_000_000, 0);
        assertEquals(0L, doiDiem(service.cuaKhach(1)).get("diemConLai"));
        mua(1, 2, 14_000_000, 0);
        assertEquals(400L, doiDiem(service.cuaKhach(1)).get("diemConLai"), "mua lại thì bù phần đã tiêu trước");
    }

    @Test
    void doiDiemSaiMucHoacDangTatThiTuChoi() {
        mua(1, 1, 90_000_000, 0);
        for (Integer sai : new Integer[] {null, 0, -500, 499, 5000}) {
            assertEquals(400, assertThrows(ApiException.class, () -> service.doiDiem(1, sai)).getStatus().value());
        }
        khach.get(0).setTrangThai(0);
        assertEquals(409, assertThrows(ApiException.class, () -> service.doiDiem(1, 500)).getStatus().value());
        khach.get(0).setTrangThai(1);
        caiDat.luu(true, 30, macDinhGui(), null, null, 0L);
        assertNull(service.cuaKhach(1).get("doiDiem"));
        assertEquals(409, assertThrows(ApiException.class, () -> service.doiDiem(1, 500)).getStatus().value());
        for (Long sai : new Long[] {-10L, 15L, 1010L}) {
            assertTrue(assertThrows(ApiException.class, () -> caiDat.luu(true, 30, macDinhGui(), null, null, sai)).getLoiTheoTruong().containsKey("giaTriDiem"));
        }
        assertTrue(phieus.isEmpty());
    }

    /* ---------- Cài đặt ---------- */

    private static List<HangRequest> macDinhGui() {
        return new ArrayList<>(CaiDatHangThanhVien.MAC_DINH.hang().stream()
                .map(h -> new HangRequest(h.ma(), h.tuTien(), h.phanTram(), h.giamToiDa(), h.donToiThieu())).toList());
    }

    @Test
    void caiDatSaiBaoLoiDungOVaGiuCaiDatCu() {
        List<HangRequest> ds = macDinhGui();
        ds.set(1, new HangRequest("VANG", 5_000_000L, 0L, 600_000L, 500_000L));
        ds.set(2, new HangRequest("KIMCUONG", null, 101L, null, -1L));
        ApiException e = assertThrows(ApiException.class, () -> caiDat.luu(true, 0, ds));
        assertEquals(400, e.getStatus().value());
        assertEquals(java.util.Set.of("soNgayHan", "VANG.tuTien", "VANG.phanTram", "VANG.giamToiDa", "KIMCUONG.tuTien",
                "KIMCUONG.phanTram", "KIMCUONG.giamToiDa", "KIMCUONG.donToiThieu"), e.getLoiTheoTruong().keySet());
        assertEquals(CaiDatHangThanhVien.MAC_DINH, caiDat.lay());
        assertThrows(ApiException.class, () -> caiDat.luu(true, 30, null));
        assertThrows(ApiException.class, () -> caiDat.luu(null, 30, macDinhGui()));
    }

    @Test
    void luuRaTepVaDocLaiTepHongThiDungMacDinh(@TempDir Path thuMuc) throws Exception {
        CaiDatHangThanhVien a = new CaiDatHangThanhVien(thuMuc.toString());
        assertEquals(CaiDatHangThanhVien.MAC_DINH, a.lay());
        List<HangRequest> ds = macDinhGui();
        ds.set(0, new HangRequest("BAC", 3_000_000L, 4L, 50_000L, 0L));
        CaiDat luu = a.luu(true, 15, ds, true, true, 200L);
        CaiDatHangThanhVien b = new CaiDatHangThanhVien(thuMuc.toString());
        assertEquals(luu, b.lay());
        assertEquals(3_000_000L, b.lay().hang().get(0).tuTien());
        // Tệp lưu từ bản trước chưa có hai mục mới: vẫn dùng được, mục mới lấy mặc định
        Path tep = thuMuc.resolve("hang-thanh-vien.json");
        Files.writeString(tep, Files.readString(tep).replaceAll("(?m)^.*(xet12Thang|giaTriDiem).*\\R", ""));
        CaiDat cu = new CaiDatHangThanhVien(thuMuc.toString()).lay();
        assertEquals(3_000_000L, cu.hang().get(0).tuTien());
        assertEquals(100L, cu.giaTriDiem());
        assertFalse(cu.xet12Thang());
        Files.writeString(thuMuc.resolve("hang-thanh-vien.json"), "{ hong");
        assertEquals(CaiDatHangThanhVien.MAC_DINH, new CaiDatHangThanhVien(thuMuc.toString()).lay());
    }

    /* ---------- Báo cập nhật ---------- */

    @Test
    void tangPhieuBaoMoiManDangXemPhieuTaiLai() {
        assertTrue(ChuDeSuKien.theoYeuCau("POST", "/api/cai-dat/hang-thanh-vien/tang-phieu").contains(ChuDeSuKien.PHIEU_GIAM_GIA));
        assertFalse(ChuDeSuKien.theoYeuCau("PUT", "/api/cai-dat/van-chuyen").contains(ChuDeSuKien.PHIEU_GIAM_GIA));
    }

    /* ---------- Tự tặng phiếu mỗi tháng ---------- */

    @Test
    void tuTang_macDinhTat_batThiTangTrongGio_khongTrung_sangThangSauTangLai() {
        HangThanhVienTuDong tuDong = new HangThanhVienTuDong(caiDat, service, null);
        java.time.LocalTime sang = java.time.LocalTime.of(9, 0);
        mua(1, 2, 6_000_000, 0);
        assertEquals(0, tuDong.chay(sang), "mặc định tắt: không tự gửi gì cho khách");
        caiDat.luu(true, 30, macDinhGui(), true);
        assertEquals(0, tuDong.chay(java.time.LocalTime.of(7, 59)));
        assertEquals(0, tuDong.chay(java.time.LocalTime.of(21, 0)), "không gửi thư ban đêm");
        assertEquals(1, tuDong.chay(sang));
        assertEquals(0, tuDong.chay(sang), "đã nhận trong tháng");
        mua(2, 1, 20_000_000, 0);
        assertEquals(1, tuDong.chay(sang), "khách vừa lên hạng");
        gio = gio.plusMonths(1);
        assertEquals(2, tuDong.chay(sang), "tháng mới mọi khách đạt hạng có phiếu mới");
        caiDat.luu(true, 20, macDinhGui());
        assertEquals(true, service.xemCaiDat().get("tuTang"), "không gửi tuTang thì giữ như cũ");
        caiDat.luu(false, 30, macDinhGui(), true);
        gio = gio.plusMonths(1);
        assertEquals(0, tuDong.chay(sang), "tắt hạng thành viên thì không tặng");
    }
}
