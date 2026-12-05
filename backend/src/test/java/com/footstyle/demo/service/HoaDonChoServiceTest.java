package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.footstyle.demo.KhoGia;
import com.footstyle.demo.entity.DanhMuc;
import com.footstyle.demo.entity.GiaoCa;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.HoaDonChiTiet;
import com.footstyle.demo.entity.LichSuHoaDon;
import com.footstyle.demo.entity.LichSuThanhToan;
import com.footstyle.demo.entity.MauSac;
import com.footstyle.demo.entity.SanPham;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.entity.ThuongHieu;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HinhAnhSanPhamRepository;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.KhachHangRepository;
import com.footstyle.demo.repository.LichSuHoaDonRepository;
import com.footstyle.demo.repository.LichSuThanhToanRepository;
import com.footstyle.demo.repository.PhieuGiamGiaKhachHangRepository;
import com.footstyle.demo.repository.PhieuGiamGiaRepository;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import com.footstyle.demo.security.XacThuc;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Hóa đơn chờ tại quầy lưu ở CSDL: thêm là trừ kho, bỏ / hủy là trả kho, đổi giá thì tách dòng, thanh toán (kèm giao hàng). */
class HoaDonChoServiceTest {

    private static final LocalDateTime LUC = CaLamMau.HOM_NAY.atTime(9, 0);

    private final CaLamMau m = new CaLamMau();
    private final List<SanPhamChiTiet> bienThes = new ArrayList<>();
    private final List<HoaDonChiTiet> chiTiets = new ArrayList<>();
    private final List<LichSuHoaDon> lichSus = new ArrayList<>();
    private final Map<Long, Double> phanTramDot = new HashMap<>();
    private final SanPhamChiTiet vot; // 4.290.000, tồn 5
    private final SanPhamChiTiet cau; // 250.000, tồn 2
    private final BanHangService banHang;
    private final HoaDonChoService service;
    private int idChiTiet = 1;

    HoaDonChoServiceTest() {
        DanhMuc votCauLong = danhMuc(1, "Vợt cầu lông");
        DanhMuc phuKien = danhMuc(2, "Phụ kiện");
        vot = bienThe(1, sanPham(1, "SP01", "Vợt Yonex Astrox 99 Pro", votCauLong), "SP01-DEN-4U-G5", "Đen", 4_290_000L, 5);
        cau = bienThe(2, sanPham(2, "SP07", "Ống cầu Thành Công", phuKien), "SP07-TRANG", "Trắng", 250_000L, 2);
        bienThe(3, sanPham(3, "SP09", "Balo Yonex", phuKien), "SP09-DEN", "Đen", 990_000L, 0); // hết hàng

        GiamGiaApDungService giam = new GiamGiaApDungService(null) {
            @Override
            public Map<Long, Double> phanTramTheoBienThe(LocalDateTime thoiDiem) {
                return phanTramDot;
            }

            @Override
            public List<Double> mucGiamCoThe(Long idBienThe, List<LocalDateTime> thoiDiems) {
                Double pt = phanTramDot.get(idBienThe);
                return pt == null || pt <= 0 ? List.of() : List.of(pt);
            }
        };
        GiaoCaService giaoCa = new GiaoCaService(m.giaoCaRepo(), m.nhanVienRepo(), m.lichRepo(), hoaDonRepo(), thanhToanRepo(), m.phuongThucRepo());
        HoaDonChiTietRepository ctRepo = chiTietRepo();
        LichSuHoaDonRepository lsRepo = lichSuRepo();
        banHang = new BanHangService(spctRepo(), KhoGia.tao(HinhAnhSanPhamRepository.class, (t, a) -> "findByTrangThaiOrderByLaAnhChinhDescIdAsc".equals(t) ? List.of() : KhoGia.KHONG_CO),
                KhoGia.tao(KhachHangRepository.class, (t, a) -> KhoGia.KHONG_CO), m.nhanVienRepo(),
                KhoGia.tao(PhieuGiamGiaRepository.class, (t, a) -> "findAll".equals(t) ? List.of() : KhoGia.KHONG_CO),
                KhoGia.tao(PhieuGiamGiaKhachHangRepository.class, (t, a) -> KhoGia.KHONG_CO),
                hoaDonRepo(), ctRepo, lsRepo, thanhToanRepo(), m.phuongThucRepo(), giam, giaoCa);
        service = new HoaDonChoService(hoaDonRepo(), ctRepo, spctRepo(), KhoGia.tao(KhachHangRepository.class, (t, a) -> KhoGia.KHONG_CO),
                m.nhanVienRepo(), lsRepo, giaoCa, giam, banHang);
        Clock dongHo = Clock.fixed(LUC.atZone(CaLamMau.VN).toInstant(), CaLamMau.VN);
        banHang.datDongHo(dongHo);
        service.datDongHo(dongHo);
        giaoCa.datDongHo(dongHo);
        moCa();
    }

    @AfterEach
    void don() {
        XacThuc.xoa();
    }

    /* ---------- dữ liệu mẫu ---------- */

    private static DanhMuc danhMuc(int id, String ten) {
        DanhMuc d = new DanhMuc();
        d.setId(id);
        d.setTen(ten);
        return d;
    }

    private static SanPham sanPham(int id, String ma, String ten, DanhMuc dm) {
        SanPham sp = new SanPham();
        sp.setId(id);
        sp.setMaSanPham(ma);
        sp.setTenSanPham(ten);
        ThuongHieu th = new ThuongHieu();
        th.setId(id);
        th.setTen("Yonex");
        sp.setThuongHieu(th);
        sp.setDanhMuc(dm);
        sp.setTrangThai(1);
        return sp;
    }

    private SanPhamChiTiet bienThe(int id, SanPham sp, String ma, String mau, long gia, int ton) {
        SanPhamChiTiet c = new SanPhamChiTiet();
        c.setId(id);
        c.setSanPham(sp);
        c.setMaSpct(ma);
        MauSac ms = new MauSac();
        ms.setId(id);
        ms.setTen(mau);
        c.setMauSac(ms);
        c.setGiaBan(gia);
        c.setSoLuongTon(ton);
        c.setTrangThai(1);
        bienThes.add(c);
        return c;
    }

    private void moCa() {
        GiaoCa g = new GiaoCa();
        g.setId(7);
        g.setMaGiaoCa("GC07");
        g.setNhanVien(m.bao);
        g.setThoiGianNhanCa(LUC.minusHours(2));
        g.setTienDauCa(BigDecimal.ZERO);
        g.setTrangThai(GiaoCa.DANG_TRONG_CA);
        m.giaoCas.add(g);
        CaLamMau.dangNhap(m.bao);
    }

    /* ---------- kho giả ---------- */

    private SanPhamChiTietRepository spctRepo() {
        return KhoGia.tao(SanPhamChiTietRepository.class, (t, a) -> switch (t) {
            case "findAll" -> new ArrayList<>(bienThes);
            case "findAllByOrderByIdDesc" -> bienThes.stream().sorted((x, y) -> y.getId() - x.getId()).toList();
            case "findById" -> bienThes.stream().filter(c -> c.getId().equals(a[0])).findFirst();
            case "truTonKho" -> {
                SanPhamChiTiet c = bienThes.stream().filter(x -> x.getId().equals(a[0])).findFirst().orElseThrow();
                int sl = (Integer) a[1];
                if (c.getSoLuongTon() < sl) yield 0;
                c.setSoLuongTon(c.getSoLuongTon() - sl);
                yield 1;
            }
            case "congTonKho" -> {
                SanPhamChiTiet c = bienThes.stream().filter(x -> x.getId().equals(a[0])).findFirst().orElseThrow();
                c.setSoLuongTon(c.getSoLuongTon() + (Integer) a[1]);
                yield 1;
            }
            default -> KhoGia.KHONG_CO;
        });
    }

    private HoaDonRepository hoaDonRepo() {
        return KhoGia.tao(HoaDonRepository.class, (t, a) -> switch (t) {
            case "findAllMaHoaDon" -> m.hoaDons.stream().map(HoaDon::getMaHoaDon).toList();
            case "findById" -> m.hoaDons.stream().filter(h -> h.getId().equals(a[0])).findFirst();
            case "saveAndFlush", "save" -> {
                HoaDon h = (HoaDon) a[0];
                if (h.getId() == null) {
                    h.setId(m.hoaDons.size() + 100);
                    m.hoaDons.add(h);
                }
                yield h;
            }
            case "delete" -> m.hoaDons.remove(a[0]);
            case "findByNhanVien_IdAndLoaiDonAndTrangThaiOrderByNgayTaoAscIdAsc" -> m.hoaDons.stream()
                    .filter(h -> h.getNhanVien() != null && h.getNhanVien().getId().equals(a[0]))
                    .filter(h -> Objects.equals(h.getLoaiDon(), a[1]) && Objects.equals(h.getTrangThai(), a[2])).toList();
            case "findByIdGiaoCaOrderByNgayTaoAsc" -> m.hoaDons.stream().filter(h -> Objects.equals(h.getIdGiaoCa(), a[0])).toList();
            case "countByKhachHang_IdAndPhieuGiamGia_IdAndTrangThaiNot" -> 0L;
            default -> KhoGia.KHONG_CO;
        });
    }

    private HoaDonChiTietRepository chiTietRepo() {
        return KhoGia.tao(HoaDonChiTietRepository.class, (t, a) -> switch (t) {
            case "save" -> {
                HoaDonChiTiet ct = (HoaDonChiTiet) a[0];
                if (ct.getId() == null) {
                    ct.setId(idChiTiet++);
                    chiTiets.add(ct);
                }
                yield ct;
            }
            case "delete" -> chiTiets.remove(a[0]);
            case "findByHoaDon_IdOrderByIdAsc" -> chiTiets.stream().filter(ct -> ct.getHoaDon().getId().equals(a[0])).toList();
            default -> KhoGia.KHONG_CO;
        });
    }

    private LichSuHoaDonRepository lichSuRepo() {
        return KhoGia.tao(LichSuHoaDonRepository.class, (t, a) -> switch (t) {
            case "save" -> {
                lichSus.add((LichSuHoaDon) a[0]);
                yield a[0];
            }
            case "findByHoaDon_IdOrderByThoiGianAscIdAsc" -> lichSus.stream().filter(l -> l.getHoaDon().getId().equals(a[0])).toList();
            case "deleteAll" -> {
                for (Object o : (Iterable<?>) a[0]) lichSus.remove(o);
                yield null;
            }
            default -> KhoGia.KHONG_CO;
        });
    }

    private LichSuThanhToanRepository thanhToanRepo() {
        return KhoGia.tao(LichSuThanhToanRepository.class, (t, a) -> switch (t) {
            case "save" -> {
                m.thanhToans.add((LichSuThanhToan) a[0]);
                yield a[0];
            }
            case "findByHoaDon_IdGiaoCa" -> m.thanhToans.stream().filter(x -> Objects.equals(x.getHoaDon().getIdGiaoCa(), a[0])).toList();
            default -> KhoGia.KHONG_CO;
        });
    }

    /* ---------- tiện ích ---------- */

    private static ApiException loi(Runnable r) {
        return assertThrows(ApiException.class, r::run);
    }

    private Integer taoHoaDon() {
        return (Integer) service.tao().get("id");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> hd) {
        return (List<Map<String, Object>>) hd.get("items");
    }

    private static BanHangService.ThanhToanChoRequest tra(long tienMat, BanHangService.GiaoHangRequest giao, Boolean xacNhanGia) {
        return new BanHangService.ThanhToanChoRequest(null, null, tienMat, 0L, null, xacNhanGia, null, giao);
    }

    /* ---------- kiểm thử ---------- */

    @Test
    void quanLyHuyHoaDonChoCuaCa_khiDongCaHo_traHangVeKho() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        assertEquals(1, cau.getSoLuongTon());
        // nhân viên không hủy được hóa đơn chờ của cả ca
        assertEquals(HttpStatus.FORBIDDEN, loi(() -> service.huyHoaDonChoCuaCa(7)).getStatus());
        CaLamMau.dangNhap(m.quanLy);
        assertEquals(1, service.huyHoaDonChoCuaCa(7).get("soHoaDonDaHuy"));
        assertEquals(2, cau.getSoLuongTon(), "hàng trả lại kho");
        assertEquals(HoaDon.DA_HUY, m.hoaDons.stream().filter(h -> h.getId().equals(id)).findFirst().orElseThrow().getTrangThai());
    }

    @Test
    void quanLy_khongCanNhanCa_banHangGanVaoCaDangMo_chungMotKet() {
        // setUp đã mở ca GC07 của Bảo: tiền quản lý thu bỏ chung két nên hóa đơn gắn vào GC07
        CaLamMau.dangNhap(m.quanLy);
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(250_000L, null, null));
        HoaDon hd = m.hoaDons.stream().filter(h -> h.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(HoaDon.HOAN_THANH, hd.getTrangThai());
        assertEquals(7, hd.getIdGiaoCa());
        assertEquals("GC07", kq.get("maGiaoCa"));
    }

    @Test
    void quanLy_khongCoCaNaoMo_vanBanDuoc_hoaDonKhongGanCa() {
        m.giaoCas.clear();
        CaLamMau.dangNhap(m.quanLy);
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(250_000L, null, null));
        assertNull(m.hoaDons.stream().filter(h -> h.getId().equals(id)).findFirst().orElseThrow().getIdGiaoCa());
        assertNull(kq.get("maGiaoCa"));
    }

    @Test
    void quanLy_caCuHomTruocChuaGiao_khongBiChan_khongGanVaoCaCu() {
        m.giaoCas.clear();
        GiaoCa cu = new GiaoCa();
        cu.setId(8);
        cu.setMaGiaoCa("GC08");
        cu.setNhanVien(m.quanLy);
        cu.setThoiGianNhanCa(LUC.minusDays(1));
        cu.setTienDauCa(BigDecimal.ZERO);
        cu.setTrangThai(GiaoCa.DANG_TRONG_CA);
        m.giaoCas.add(cu);
        CaLamMau.dangNhap(m.quanLy);
        Integer id = taoHoaDon();
        assertNull(m.hoaDons.stream().filter(h -> h.getId().equals(id)).findFirst().orElseThrow().getIdGiaoCa());
    }

    @Test
    void nhanVien_chuaNhanCa_vanBiChan() {
        // Bảo đang giữ ca, Ánh chưa nhận ca: mỗi ca một nhân viên nên Ánh không bán nhờ ca của Bảo được
        CaLamMau.dangNhap(m.anh);
        ApiException e = loi(this::taoHoaDon);
        assertEquals("CHUA_NHAN_CA", e.getCode());
    }

    @Test
    void themSanPham_truKhoNgay_taoChiTiet_congDonCungGia() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 2));
        Map<String, Object> hd = service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        assertEquals(2, vot.getSoLuongTon(), "5 - 3: kho trừ ngay khi thêm vào hóa đơn chờ");
        assertEquals(1, items(hd).size(), "cùng giá thì cộng dồn vào một dòng");
        assertEquals(3, items(hd).get(0).get("soLuong"));
        assertEquals(12_870_000L, hd.get("tongTienHang"));
        HoaDon trongCsdl = m.hoaDons.stream().filter(h -> h.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(HoaDon.CHO_XAC_NHAN, trongCsdl.getTrangThai());
        assertEquals(7, trongCsdl.getIdGiaoCa());
    }

    @Test
    void themQuaTonKho_baoHetHang_khongTruKho() {
        Integer id = taoHoaDon();
        ApiException e = loi(() -> service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 3)));
        assertEquals(HttpStatus.CONFLICT, e.getStatus());
        assertEquals("HET_HANG", e.getCode());
        assertTrue(e.getMessage().contains("chỉ còn 2"));
        assertEquals(2, cau.getSoLuongTon());
        assertTrue(chiTiets.isEmpty());
    }

    /** Góp ý 16/11 [00:00–00:44]: dòng cũ giữ giá cũ; thêm lại khi giá đổi thì hỏi (GIA_THAY_DOI), OK mới tách dòng giá mới. */
    @Test
    void doiGiaRoiThemCungSanPham_hoiTruoc_okThiTachDong_dongCuGiuGiaCu_thanhToanTheoGiaTungDong() {
        Integer id = taoHoaDon();
        Map<String, Object> hd = service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        Integer idDongCu = (Integer) items(hd).get(0).get("id");
        phanTramDot.put(1L, 10.0); // đợt giảm giá 10% vừa bắt đầu

        ApiException hoi = loi(() -> service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1)));
        assertEquals("GIA_THAY_DOI", hoi.getCode(), "chưa bấm OK thì chưa thêm");
        assertEquals(4_290_000L, hoi.getChiTiet().get("donGiaCu"));
        assertEquals(3_861_000L, hoi.getChiTiet().get("donGiaMoi"));
        assertEquals(1, hoi.getChiTiet().get("soLuong"));
        assertEquals(1, items(service.danhSach().get(0)).size(), "bị hỏi thì hóa đơn chưa đổi");
        assertEquals(4, vot.getSoLuongTon(), "bị hỏi thì chưa trừ kho");

        hd = service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1, true));
        assertEquals(2, items(hd).size(), "OK thì thêm dòng mới theo giá mới");
        assertEquals(4_290_000L, items(hd).get(0).get("donGia"), "dòng cũ giữ giá cũ");
        assertEquals(true, items(hd).get(0).get("giaDoi"));
        assertEquals(3_861_000L, items(hd).get(1).get("donGia"));
        // Góp ý 23/11: dòng giá mới nhớ giá trước khi đổi (chữ đỏ), dòng cũ thì không
        assertNull(items(hd).get(0).get("giaTruocDoi"));
        assertEquals(4_290_000L, items(hd).get(1).get("giaTruocDoi"));

        hd = service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        assertEquals(2, items(hd).size(), "đã có dòng giá mới thì gộp vào, không hỏi lại");
        assertEquals(4_290_000L, items(hd).get(1).get("giaTruocDoi"), "gộp thêm vẫn giữ giá trước");
        assertEquals(2, items(hd).get(1).get("soLuong"));

        ApiException tang = loi(() -> service.doiSoLuong(id, idDongCu, new HoaDonChoService.SoLuongRequest(2)));
        assertEquals("GIA_THAY_DOI", tang.getCode(), "tăng số lượng ở dòng giá cũ cũng phải hỏi");
        assertEquals(1, tang.getChiTiet().get("soLuong"));

        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(20_000_000L, null, null));
        assertEquals(4_290_000L + 3_861_000L * 2, ((Number) kq.get("thanhTien")).longValue(), "thanh toán theo giá từng dòng, không cần cập nhật giá");
    }

    @Test
    void suaPhanTramCuaDot_dongCuGiuPhanTramVaGiaGocDotCu_dongThemSauTheoDotMoi() {
        phanTramDot.put(1L, 20.0);
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        phanTramDot.put(1L, 30.0); // quản lý sửa thẳng đợt đang chạy 20% -> 30%: không còn đợt 20% nào để dò lại

        Map<String, Object> hd = service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1, true));
        Map<String, Object> cu = items(hd).get(0);
        assertEquals(3_432_000L, cu.get("donGia"), "dòng cũ giữ giá đợt cũ");
        assertEquals(4_290_000L, cu.get("giaGoc"), "giá gốc gạch ngang của dòng cũ là giá niêm yết lúc thêm");
        assertEquals(20.0, cu.get("phanTramGiam"), "dòng cũ vẫn hiện -20%, không đổi theo đợt mới");
        Map<String, Object> moi = items(hd).get(1);
        assertEquals(3_003_000L, moi.get("donGia"));
        assertEquals(4_290_000L, moi.get("giaGoc"));
        assertEquals(30.0, moi.get("phanTramGiam"), "dòng thêm sau theo đợt mới");
    }

    /** Xóa dòng giá cũ làm dòng giá mới dồn lên đầu biến thể thì bỏ "giá trước khi đổi" (mất chữ đỏ), khởi động lại backend vẫn mất. */
    @Test
    void xoaDongGiaCu_dongGiaMoiDonLenDauMatGiaTruoc(@org.junit.jupiter.api.io.TempDir java.nio.file.Path thuMuc) {
        service.setGiaLucThemKho(new GiaLucThemKho(thuMuc.toString()));
        Integer id = taoHoaDon();
        Integer idCu = (Integer) items(service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1))).get(0).get("id");
        phanTramDot.put(1L, 10.0);
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1, true));
        Map<String, Object> hd = service.xoaDong(id, idCu);
        assertEquals(1, items(hd).size());
        assertEquals(3_861_000L, items(hd).get(0).get("donGia"));
        assertNull(items(hd).get(0).get("giaTruocDoi"), "xóa dòng giá cũ -> dòng dồn lên đầu không còn giá trước khi đổi");
        service.setGiaLucThemKho(new GiaLucThemKho(thuMuc.toString())); // khởi động lại
        assertNull(items(service.danhSach().get(0)).get(0).get("giaTruocDoi"));
    }

    /** 21/11: giá lúc thêm ghi ra tệp, khởi động lại backend (kho mới đọc lại tệp) dòng cũ vẫn đúng % + giá gốc của đợt cũ. */
    @Test
    void khoiDongLaiBackend_dongCuVanDungPhanTramVaGiaGocDotCu(@org.junit.jupiter.api.io.TempDir java.nio.file.Path thuMuc) throws Exception {
        service.setGiaLucThemKho(new GiaLucThemKho(thuMuc.toString()));
        phanTramDot.put(1L, 20.0);
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        assertTrue(java.nio.file.Files.exists(thuMuc.resolve("gia-luc-them.json")), "đã ghi ra tệp");

        // Khởi động lại: kho mới chỉ còn dữ liệu trong tệp; quản lý sửa đợt 20% -> 30% và tăng giá niêm yết (không dò ra được nữa)
        service.setGiaLucThemKho(new GiaLucThemKho(thuMuc.toString()));
        phanTramDot.put(1L, 30.0);
        vot.setGiaBan(4_590_000L);

        Map<String, Object> cu = items(service.danhSach().get(0)).get(0);
        assertEquals(3_432_000L, cu.get("donGia"));
        assertEquals(4_290_000L, cu.get("giaGoc"), "giá gốc gạch là giá niêm yết lúc thêm");
        assertEquals(20.0, cu.get("phanTramGiam"), "vẫn -20% của đợt lúc thêm");

        // Bỏ dòng thì xóa luôn khỏi tệp
        service.xoaDong(id, (Integer) cu.get("id"));
        assertFalse(java.nio.file.Files.readString(thuMuc.resolve("gia-luc-them.json")).contains("\"" + cu.get("id") + "\""));
    }

    /** Tệp chỉ giữ dòng của hóa đơn đang chờ: hủy hóa đơn chờ / thanh toán xong thì bỏ các dòng đó khỏi tệp. */
    @Test
    void huyHoacThanhToan_boDongKhoiTepGiaLucThem(@org.junit.jupiter.api.io.TempDir java.nio.file.Path thuMuc) throws Exception {
        GiaLucThemKho kho = new GiaLucThemKho(thuMuc.toString());
        service.setGiaLucThemKho(kho);
        banHang.setGiaLucThemKho(kho);
        java.nio.file.Path tep = thuMuc.resolve("gia-luc-them.json");

        Integer huy = taoHoaDon();
        Integer idHuy = (Integer) items(service.themSanPham(huy, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1))).get(0).get("id");
        Integer ban = taoHoaDon();
        Integer idBan = (Integer) items(service.themSanPham(ban, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1))).get(0).get("id");
        assertTrue(kho.coDong(idHuy) && kho.coDong(idBan));

        service.huy(huy);
        assertFalse(kho.coDong(idHuy), "hủy hóa đơn chờ thì bỏ dòng");
        banHang.thanhToanHoaDonCho(ban, tra(10_000_000L, null, null));
        assertFalse(kho.coDong(idBan), "thanh toán xong thì bỏ dòng");
        assertFalse(java.nio.file.Files.readString(tep).contains("\"" + idBan + "\""));
    }

    @Test
    void tangGiaNiemYet_khongCoDot_dongCuKhongHienGiamGiaGia() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        vot.setGiaBan(4_590_000L);

        Map<String, Object> cu = items(service.danhSach().get(0)).get(0);
        assertEquals(4_290_000L, cu.get("donGia"));
        assertEquals(4_290_000L, cu.get("giaGoc"), "không gạch giá 4.590.000 như thể đang giảm");
        assertEquals(0.0, cu.get("phanTramGiam"));
        assertEquals(true, cu.get("giaDoi"), "vẫn báo dòng có giá khác giá hiện tại");
    }

    @Test
    void doGiaGocDongCu_khiKhongConDotCu_coiGiaNiemYetKhongDoi() {
        // Backend khởi động lại (mất giá lúc thêm đã nhớ): đợt 20% đã bị sửa thành 30%, chỉ còn mức 30%
        assertEquals(4_290_000L, HoaDonChoService.giaGocChoDong(3_432_000L, 4_290_000L, List.of(30.0), 30.0));
        assertEquals(20.0, HoaDonChoService.phanTramChoDong(3_432_000L, 4_290_000L, List.of(30.0), 30.0));
        // Đổi giá niêm yết (đợt 20% vẫn chạy): tính ngược ra giá niêm yết cũ tròn nghìn
        assertEquals(4_290_000L, HoaDonChoService.giaGocChoDong(3_432_000L, 3_990_000L, List.of(20.0), 20.0));
    }

    @Test
    void doiSoLuong_xoaDong_huy_traLaiKho() {
        Integer id = taoHoaDon();
        Map<String, Object> hd = service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1));
        Integer idCt = (Integer) items(hd).get(0).get("id");
        service.doiSoLuong(id, idCt, new HoaDonChoService.SoLuongRequest(4));
        assertEquals(1, vot.getSoLuongTon());
        assertEquals("HET_HANG", loi(() -> service.doiSoLuong(id, idCt, new HoaDonChoService.SoLuongRequest(7))).getCode());
        service.doiSoLuong(id, idCt, new HoaDonChoService.SoLuongRequest(2));
        assertEquals(3, vot.getSoLuongTon(), "giảm số lượng thì trả bớt về kho");
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 2));
        service.xoaDong(id, idCt);
        assertEquals(5, vot.getSoLuongTon());
        service.huy(id);
        assertEquals(2, cau.getSoLuongTon(), "hủy hóa đơn chờ trả hết hàng về kho");
        HoaDon h = m.hoaDons.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(HoaDon.DA_HUY, h.getTrangThai());
        assertEquals("HOA_DON_CHO_DA_DONG", loi(() -> service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(vot.getId(), 1))).getCode());
    }

    @Test
    void huyHoaDonRong_xoaHan() {
        Integer id = taoHoaDon();
        service.huy(id);
        assertTrue(m.hoaDons.stream().noneMatch(h -> h.getId().equals(id)));
        assertTrue(service.danhSach().isEmpty());
    }

    @Test
    void thanhToanTaiQuay_hoanThanhNgay_khongTruKhoLanHai() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 2));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(600_000L, null, null));
        assertEquals(500_000L, kq.get("thanhTien"));
        assertEquals(100_000L, kq.get("tienThua"));
        assertEquals(0, cau.getSoLuongTon(), "kho đã trừ lúc thêm, thanh toán không trừ thêm");
        HoaDon h = m.hoaDons.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(HoaDon.HOAN_THANH, h.getTrangThai());
        assertEquals(HoaDon.TAI_QUAY, h.getLoaiDon());
        assertEquals(1, m.thanhToans.size());
        assertTrue(service.danhSach().isEmpty());
    }

    @Test
    void thanhToanCoGiaoHang_tinhPhiShip_sangChoGiaoHang_khongCanXacNhan() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        ApiException e = loi(() -> banHang.thanhToanHoaDonCho(id, tra(300_000L, new BanHangService.GiaoHangRequest(" ", "123", "ngắn"), null)));
        assertEquals(List.of("hoTen", "sdt", "diaChi"), List.copyOf(e.getLoiTheoTruong().keySet()));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(275_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901 000 001", "Số 15 ngõ 120 Trần Phú, Hà Đông, Hà Nội"), null));
        assertEquals(275_000L, kq.get("thanhTien"), "250.000 + 25.000 giao trong Hà Nội (phường)");
        HoaDon h = m.hoaDons.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(HoaDon.GIAO_HANG, h.getLoaiDon());
        assertEquals(HoaDon.CHO_LAY_HANG, h.getTrangThai(), "đã trả tiền tại quầy nên bỏ qua bước chờ xác nhận");
        assertEquals("0901000001", h.getSdtNguoiNhan());
        assertTrue(lichSus.stream().anyMatch(l -> "Chờ giao hàng".equals(l.getHanhDong())));
    }

    @Test
    void giaoHangChonTinhPhuong_phiTheoTinh_ghepDiaChi_ghiDonViVanChuyen() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        ApiException e = loi(() -> banHang.thanhToanHoaDonCho(id, tra(300_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", " ", "", null), null)));
        assertEquals(List.of("tinhThanh", "phuongXa", "diaChi"), List.copyOf(e.getLoiTheoTruong().keySet()));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(275_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 15 ngõ 120 Trần Phú", "Thành phố Hà Nội", "Phường Hà Đông"), null));
        assertEquals(275_000L, kq.get("thanhTien"), "250.000 + 25.000 (Hà Nội, phường)");
        HoaDon h = m.hoaDons.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
        assertEquals("Số 15 ngõ 120 Trần Phú, Phường Hà Đông, Thành phố Hà Nội", h.getDiaChiGiaoHang());
        assertEquals(BanHangService.DON_VI_VAN_CHUYEN, h.getDonViVanChuyen());
    }

    @Test
    void giaoHang_nhanVienNhapPhi_layDungSoDaNhap_khongDuocAm() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        ApiException e = loi(() -> banHang.thanhToanHoaDonCho(id, tra(320_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 15 ngõ 120 Trần Phú", "Thành phố Hà Nội", "Phường Hà Đông", -1L), null)));
        assertEquals("Phí vận chuyển không được âm.", e.getMessage());
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(320_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 15 ngõ 120 Trần Phú", "Thành phố Hà Nội", "Phường Hà Đông", 70_000L), null));
        assertEquals(70_000L, kq.get("phiVanChuyen"), "lấy số nhân viên nhập, không theo bảng phí");
        assertEquals(320_000L, kq.get("thanhTien"), "250.000 + 70.000");
        HoaDon h = m.hoaDons.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(70_000L, h.getPhiVanChuyen().longValue());
    }

    /** Góp ý 18/11 [02:14] "ship chưa thấy API": nhân viên không nhập phí thì tính theo quãng đường (API bản đồ). */
    @Test
    void giaoHang_nhanVienKhongNhapPhi_tinhTheoQuangDuongBanDo() {
        CaiDatVanChuyenService caiDat = CaiDatVanChuyenService.trongBoNho(false, 2_000_000L, 40_000L);
        banHang.setCaiDatVanChuyen(caiDat);
        banHang.setPhiVanChuyen(new PhiVanChuyenService(caiDat, PhiVanChuyenServiceTest.banDoGia(1497.4), "Cửa hàng", 10, 50, 1000, true));
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(320_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 8 Lê Duẩn", "Thành phố Hồ Chí Minh", "Phường Sài Gòn", null), null));
        assertEquals(70_000L, kq.get("phiVanChuyen"), "1.497 km: 40.000 cho 10 km đầu + 30 bước 50 km × 1.000");
        assertEquals(320_000L, kq.get("thanhTien"));
    }

    @Test
    void ketCa_khiConHoaDonCho_bichan() {
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        GiaoCaService giaoCa = new GiaoCaService(m.giaoCaRepo(), m.nhanVienRepo(), m.lichRepo(), hoaDonRepo(), thanhToanRepo(), m.phuongThucRepo());
        ApiException e = loi(() -> giaoCa.ketCa(new GiaoCaService.KetCaRequest(BigDecimal.ZERO, BigDecimal.ZERO, null, null)));
        assertEquals("CON_HOA_DON_CHO", e.getCode());
        assertEquals(0, giaoCa.tongKet(m.giaoCas.get(m.giaoCas.size() - 1)).get("soHoaDon"), "hóa đơn chờ chưa tính vào tổng kết ca");
    }

    @Test
    void locSanPham_moiNhatTruoc_anHetHang_locDanhMucVaKhoangGia() {
        Map<String, Object> kq = banHang.locSanPham(new BanHangService.LocSanPham(null, null, null, null, null, null, null, null, null, null));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> ds = (List<Map<String, Object>>) kq.get("items");
        assertEquals(List.of("SP07-TRANG", "SP01-DEN-4U-G5"), ds.stream().map(x -> x.get("ma")).toList(), "mới nhất trước, bỏ sản phẩm hết hàng");
        assertEquals(2, kq.get("tongSo"));
        kq = banHang.locSanPham(new BanHangService.LocSanPham(null, 2, null, null, null, null, null, null, null, null));
        assertEquals(1, kq.get("tongSo"));
        kq = banHang.locSanPham(new BanHangService.LocSanPham(null, null, null, null, null, null, 1_000_000L, 5_000_000L, null, null));
        assertEquals(1, kq.get("tongSo"));
        assertEquals(HttpStatus.BAD_REQUEST,
                loi(() -> banHang.locSanPham(new BanHangService.LocSanPham(null, null, null, null, null, null, 9L, 1L, null, null))).getStatus(),
                "giá từ lớn hơn giá đến");
        kq = banHang.locSanPham(new BanHangService.LocSanPham(null, null, null, null, null, null, null, null, 0, 1));
        assertEquals(2, kq.get("soTrang"));
    }

    @Test
    void giaoHang_donChuaDatNguongMienPhi_thuPhiQuanLyCai() {
        banHang.setCaiDatVanChuyen(CaiDatVanChuyenService.trongBoNho(true, 500_000L));
        // 1 ống cầu 250.000: chưa đạt 500.000 nên thu phí giao hàng (không có bản đồ: tạm tính theo bảng tỉnh, TP HCM 50.000)
        Integer duoi = taoHoaDon();
        service.themSanPham(duoi, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 1));
        Map<String, Object> kqDuoi = banHang.thanhToanHoaDonCho(duoi, tra(300_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 8 Lê Duẩn", "Thành phố Hồ Chí Minh", "Phường Bến Nghé"), null));
        assertEquals(50_000L, kqDuoi.get("phiVanChuyen"), "chưa đạt ngưỡng: thu phí giao hàng");
        assertEquals(300_000L, kqDuoi.get("thanhTien"));
    }

    @Test
    void giaoHang_donDungBangNguong_mienPhi_boQuaPhiNhapTay() {
        banHang.setCaiDatVanChuyen(CaiDatVanChuyenService.trongBoNho(true, 500_000L));
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 2));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(500_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 8 Lê Duẩn", "Thành phố Hồ Chí Minh", "Phường Bến Nghé", 70_000L), null));
        assertEquals(0L, kq.get("phiVanChuyen"), "500.000 đúng bằng ngưỡng: miễn phí, dù nhân viên nhập 70.000");
        assertEquals(500_000L, kq.get("thanhTien"));
        HoaDon h = m.hoaDons.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
        assertEquals(0L, h.getPhiVanChuyen().longValue());
        assertEquals(HoaDon.CHO_LAY_HANG, h.getTrangThai());
    }

    @Test
    void giaoHang_tatMienPhiTheoGiaTriDon_vanThuPhiQuanLyCai() {
        banHang.setCaiDatVanChuyen(CaiDatVanChuyenService.trongBoNho(false, 500_000L));
        Integer id = taoHoaDon();
        service.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(cau.getId(), 2));
        Map<String, Object> kq = banHang.thanhToanHoaDonCho(id, tra(550_000L,
                new BanHangService.GiaoHangRequest("Nguyễn Thị Lan", "0901000001", "Số 8 Lê Duẩn", "Thành phố Hồ Chí Minh", "Phường Bến Nghé"), null));
        assertEquals(50_000L, kq.get("phiVanChuyen"));
        assertEquals(550_000L, kq.get("thanhTien"));
    }
}
