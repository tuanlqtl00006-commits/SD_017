package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.footstyle.demo.dto.HoaDonTrangThaiRequest;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Nhiều chi nhánh trên CSDL thật (mọi thay đổi trong test đều được trả lại sau mỗi bài). */
@SpringBootTest(properties = "app.gia-luc-them-dir=target/test-cai-dat")
@Transactional
class ChiNhanhCsdlTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;
    @Autowired private KhoChiNhanh kho;
    @Autowired private ChiNhanhService chiNhanh;
    @Autowired private ChuyenHangService chuyenHang;
    @Autowired private BanHangService banHang;
    @Autowired private HoaDonChoService hoaDonCho;
    @Autowired private HoaDonService hoaDon;
    @Autowired private GiaoCaService giaoCa;
    @Autowired private ThongKeService thongKe;

    private int chinh;
    private int cn2;
    private int sp1;
    private int sp2;
    private int idNv;
    private int idNvKhac;

    @BeforeEach
    void dung() {
        quanLy();
        chinh = kho.idChinh();
        jdbc.update("UPDATE giao_ca SET trang_thai = 2, thoi_gian_ket_ca = ISNULL(thoi_gian_ket_ca, GETDATE()) WHERE trang_thai = 1");
        List<Integer> nv = jdbc.queryForList("SELECT id FROM nhan_vien WHERE trang_thai = 1 AND ma_nhan_vien <> 'NV01' ORDER BY id", Integer.class);
        idNv = nv.get(0);
        idNvKhac = nv.get(1);
        jdbc.update("DELETE FROM lich_lam_viec WHERE ngay_lam >= CAST(GETDATE() AS date) AND id NOT IN (SELECT id_lich_lam_viec FROM giao_ca WHERE id_lich_lam_viec IS NOT NULL)");
        List<Integer> sp = jdbc.queryForList("SELECT TOP 2 c.id FROM san_pham_chi_tiet c JOIN san_pham s ON s.id = c.id_san_pham WHERE c.trang_thai = 1 AND s.trang_thai = 1 ORDER BY c.id", Integer.class);
        sp1 = sp.get(0);
        sp2 = sp.get(1);
        jdbc.update("UPDATE san_pham_chi_tiet SET so_luong_ton = 20 WHERE id IN (?, ?)", sp1, sp2);
        em.clear();
    }

    @AfterEach
    void don() {
        XacThuc.xoa();
    }

    private void moChiNhanh2() {
        List<Map<String, Object>> ds = chiNhanh.them(new ChiNhanhService.ChiNhanhRequest("Chi nhánh thử", "Số 1 phố Thử, Hà Nội", ""));
        cn2 = (Integer) ds.get(ds.size() - 1).get("id");
    }

    private void quanLy() {
        dangNhap(jdbc.queryForObject("SELECT id FROM nhan_vien WHERE ma_nhan_vien = 'NV01'", Integer.class), NguoiDung.QUAN_LY);
    }

    private void dangNhap(int id, String vaiTro) {
        XacThuc.dat(new NguoiDung(NguoiDung.LOAI_NHAN_VIEN, id, "NVT", "Người thử", vaiTro, "thu@thu.vn"));
    }

    /** Chuyển hàng từ chi nhánh chính sang chi nhánh 2 và nhận đủ. */
    private int chuyen(int idSp, int sl) {
        int id = (Integer) chuyenHang.lapPhieu(new ChuyenHangService.LapPhieuRequest(chinh, cn2, null, List.of(new ChuyenHangService.Dong(idSp, sl)))).get(0).get("id");
        chuyenHang.nhan(id, null);
        return id;
    }

    private int tong(int idSp) {
        return jdbc.queryForObject("SELECT so_luong_ton FROM san_pham_chi_tiet WHERE id = ?", Integer.class, idSp);
    }

    private void moCa(int nv, Integer cn) {
        jdbc.update("INSERT INTO giao_ca (ma_giao_ca, id_nhan_vien, thoi_gian_nhan_ca, tien_dau_ca, trang_thai) VALUES (?, ?, GETDATE(), 0, 1)", "GCT" + nv, nv);
        if (cn != null) kho.ganCa(jdbc.queryForObject("SELECT id FROM giao_ca WHERE ma_giao_ca = ?", Integer.class, "GCT" + nv), cn);
    }

    private int donOnline(int... spSl) {
        jdbc.update("INSERT INTO hoa_don (ma_hoa_don, loai_hoa_don, tong_tien, thanh_tien, trang_thai, id_phuong_thuc_thanh_toan, ho_ten_nguoi_nhan, sdt_nguoi_nhan, dia_chi_giao_hang) "
                + "VALUES ('HDTHUCN', 2, 100000, 100000, 1, (SELECT TOP 1 id_phuong_thuc_thanh_toan FROM hoa_don WHERE loai_hoa_don = 2 AND trang_thai = 6 ORDER BY id DESC), N'Khách', '0912345678', N'Hà Nội')");
        int id = jdbc.queryForObject("SELECT id FROM hoa_don WHERE ma_hoa_don = 'HDTHUCN'", Integer.class);
        for (int i = 0; i < spSl.length; i += 2) {
            jdbc.update("INSERT INTO hoa_don_chi_tiet (id_hoa_don, id_san_pham_chi_tiet, so_luong, don_gia, thanh_tien) VALUES (?, ?, ?, 50000, 50000)", id, spSl[i], spSl[i + 1]);
        }
        return id;
    }

    private static HoaDonTrangThaiRequest sang(int trangThai) {
        return new HoaDonTrangThaiRequest(trangThai, "Thử chi nhánh", null);
    }

    private static ApiException loi(org.junit.jupiter.api.function.Executable e) {
        return assertThrows(ApiException.class, e);
    }

    /* ===================== */

    @Test
    void motChiNhanh_yNhuCu() {
        assertFalse(kho.nhieu());
        assertEquals(20, kho.ton(null, sp1));
        assertTrue(kho.tru(null, sp1, 20));
        assertFalse(kho.tru(null, sp1, 1));
        assertEquals(0, tong(sp1));
        assertEquals("", kho.oDau(null));
        assertEquals(List.of(), thongKe.tongHop(null, null, null).get("theoChiNhanh"));
        assertNull(hoaDon.getDanhSachCoLoc(null, null, null, null, null, null, PageRequest.of(0, 1)).getContent().get(0).getTenChiNhanh());
    }

    @Test
    void chuyenHang_tongKhongTinhHangDangDi_nhanThieuPhaiGhiLyDo_khongNhanHaiLan() {
        moChiNhanh2();
        var ds = chuyenHang.lapPhieu(new ChuyenHangService.LapPhieuRequest(chinh, cn2, "Hàng Tết", List.of(
                new ChuyenHangService.Dong(sp1, 5), new ChuyenHangService.Dong(sp1, 3), new ChuyenHangService.Dong(sp2, 2))));
        int id = (Integer) ds.get(0).get("id");
        assertEquals(12, tong(sp1), "gộp 5 + 3, hàng đang đi không bán được");
        assertEquals(12, kho.ton(null, sp1));
        assertEquals(0, kho.ton(cn2, sp1));

        var thieu = List.of(new ChuyenHangService.Dong(sp1, 7));
        assertTrue(loi(() -> chuyenHang.nhan(id, new ChuyenHangService.NhanRequest("", thieu))).getMessage().contains("lý do"));
        assertThrows(ApiException.class, () -> chuyenHang.nhan(id, new ChuyenHangService.NhanRequest("x", List.of(new ChuyenHangService.Dong(sp1, 9)))));
        chuyenHang.nhan(id, new ChuyenHangService.NhanRequest("Vỡ 1 cây", thieu));
        assertEquals(19, tong(sp1));
        assertEquals(12, kho.ton(null, sp1));
        assertEquals(7, kho.ton(cn2, sp1));
        assertEquals(2, kho.ton(cn2, sp2));
        assertThrows(ApiException.class, () -> chuyenHang.nhan(id, null));
        assertThrows(ApiException.class, () -> chuyenHang.huy(id, new ChuyenHangService.HuyRequest("nhầm")));
        assertEquals(19, tong(sp1));
    }

    @Test
    void huyPhieu_traHangVeNoiGui_vaKhongGuiQuaSoDangCo() {
        moChiNhanh2();
        chuyen(sp1, 6);
        assertTrue(loi(() -> chuyenHang.lapPhieu(new ChuyenHangService.LapPhieuRequest(chinh, cn2, null, List.of(new ChuyenHangService.Dong(sp1, 15)))))
                .getMessage().contains("chỉ còn 14"));
        assertEquals(20, tong(sp1));
        int id = (Integer) chuyenHang.lapPhieu(new ChuyenHangService.LapPhieuRequest(cn2, chinh, null, List.of(new ChuyenHangService.Dong(sp1, 6)))).get(0).get("id");
        assertEquals(0, kho.ton(cn2, sp1));
        chuyenHang.huy(id, new ChuyenHangService.HuyRequest("Đổi ý"));
        assertEquals(6, kho.ton(cn2, sp1));
        assertEquals(14, kho.ton(null, sp1));
        assertEquals(20, tong(sp1));
    }

    @Test
    void nhanVien_chiNhanPhieuVeChiNhanhMinh_khongLapKhongHuy() {
        moChiNhanh2();
        chiNhanh.chuyenNhanVien(idNv, cn2);
        int id = (Integer) chuyenHang.lapPhieu(new ChuyenHangService.LapPhieuRequest(chinh, cn2, null, List.of(new ChuyenHangService.Dong(sp1, 2)))).get(0).get("id");
        dangNhap(idNvKhac, NguoiDung.NHAN_VIEN);
        assertThrows(ApiException.class, () -> chuyenHang.nhan(id, null));
        dangNhap(idNv, NguoiDung.NHAN_VIEN);
        assertThrows(ApiException.class, () -> chuyenHang.huy(id, new ChuyenHangService.HuyRequest("x")));
        assertThrows(ApiException.class, () -> chuyenHang.lapPhieu(new ChuyenHangService.LapPhieuRequest(cn2, chinh, null, List.of(new ChuyenHangService.Dong(sp1, 1)))));
        chuyenHang.nhan(id, null);
        assertEquals(2, kho.ton(cn2, sp1));
    }

    @Test
    void banTaiQuay_chiBanHangCuaChiNhanhMinh_huyThiTraVeDungCho() {
        moChiNhanh2();
        chiNhanh.chuyenNhanVien(idNv, cn2);
        chuyen(sp1, 3);
        moCa(idNv, cn2);
        dangNhap(idNv, NguoiDung.NHAN_VIEN);

        String ma = jdbc.queryForObject("SELECT ma_spct FROM san_pham_chi_tiet WHERE id = ?", String.class, sp1);
        assertEquals(3, banHang.timTheoMa(ma).get("tonKho"));
        int id = (Integer) hoaDonCho.tao().get("id");
        assertEquals(cn2, kho.cuaHoaDon(id));
        ApiException e = loi(() -> hoaDonCho.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(sp1, 4)));
        assertTrue(e.getMessage().contains("chỉ còn 3") && e.getMessage().contains("Chi nhánh thử"), e.getMessage());
        hoaDonCho.themSanPham(id, new HoaDonChoService.ThemSanPhamRequest(sp1, 2));
        assertEquals(1, kho.ton(cn2, sp1));
        assertEquals(17, kho.ton(null, sp1), "không đụng hàng chi nhánh chính");
        hoaDonCho.huy(id);
        assertEquals(3, kho.ton(cn2, sp1));
        assertEquals(20, tong(sp1));
        assertTrue(Objects.requireNonNull(assertThrows(ApiException.class, () -> { quanLy(); chiNhanh.chuyenNhanVien(idNv, chinh); }).getMessage()).contains("đang trong ca"));
    }

    @Test
    void moiChiNhanhMotCa_nguoiNhanBanGiaoCungChiNhanh() {
        moChiNhanh2();
        chiNhanh.chuyenNhanVien(idNv, cn2);
        moCa(idNvKhac, null);
        dangNhap(idNv, NguoiDung.NHAN_VIEN);
        assertNull(giaoCa.hienTai().get("caKhacDangMo"), "ca ở chi nhánh chính không chặn chi nhánh 2");
        assertTrue(giaoCa.nhanVienNhanBanGiao().stream().noneMatch(m -> Objects.equals(m.get("id"), idNvKhac)));
        assertTrue(kho.caGiaoGanNhat(cn2) == null && kho.caGiaoGanNhat(null) != null, "két chi nhánh mới chưa có tiền ca trước");
    }

    @Test
    void donOnline_tuChonNoiDuHang_traVeDungNoi() {
        moChiNhanh2();
        chuyen(sp1, 15);
        int id = donOnline(sp1, 10);
        hoaDon.doiTrangThai(id, sang(HoaDon.DA_XAC_NHAN));
        assertEquals(cn2, kho.cuaHoaDon(id), "chi nhánh chính còn 5, không đủ");
        assertEquals(5, kho.ton(cn2, sp1));
        assertEquals(5, kho.ton(null, sp1));
        em.flush();
        jdbc.update("UPDATE hoa_don SET trang_thai = ? WHERE id = ?", HoaDon.GIAO_THAT_BAI, id); // chỉ bước này mới hủy được sau khi đã trừ kho
        em.clear();
        hoaDon.doiTrangThai(id, sang(HoaDon.DA_HUY));
        assertEquals(15, kho.ton(cn2, sp1));
        assertEquals(20, tong(sp1));
    }

    @Test
    void donOnline_hangNamHaiNoi_baoRoDeChuyenHang_vaChonTayDuoc() {
        moChiNhanh2();
        chuyen(sp1, 18);
        int id = donOnline(sp1, 5, sp2, 5);
        ApiException e = loi(() -> hoaDon.doiTrangThai(id, sang(HoaDon.DA_XAC_NHAN)));
        assertTrue(e.getMessage().contains("Chi nhánh thử còn 18") && e.getMessage().contains("chuyển hàng"), e.getMessage());
        assertEquals(20, tong(sp1) , "không trừ gì");
        assertEquals(20, tong(sp2));

        chuyen(sp2, 5);
        @SuppressWarnings("unchecked")
        Map<String, Object> cn = (Map<String, Object>) ((Map<String, Object>) hoaDon.chonChiNhanh(id, chinh).get("hoaDon")).get("chiNhanh");
        assertEquals(true, cn.get("daChon"));
        assertThrows(ApiException.class, () -> hoaDon.doiTrangThai(id, sang(HoaDon.DA_XAC_NHAN)), "đã chọn tay chi nhánh chính thì không tự đổi nơi khác");
        hoaDon.chonChiNhanh(id, cn2);
        hoaDon.doiTrangThai(id, sang(HoaDon.DA_XAC_NHAN));
        assertEquals(13, kho.ton(cn2, sp1));
        assertEquals(0, kho.ton(cn2, sp2));
        assertThrows(ApiException.class, () -> hoaDon.chonChiNhanh(id, chinh), "đã trừ kho thì không đổi được");
    }

    @Test
    void truCaDon_thieuMotMon_traLaiMonDaTru() {
        moChiNhanh2();
        int id = donOnline(sp1, 1);
        assertFalse(kho.truCaDon(id, new TreeMap<>(Map.of(sp1, 5, sp2, 99))));
        assertEquals(20, tong(sp1));
        assertNull(kho.cuaHoaDon(id));
        assertFalse(kho.daChonChiNhanh(id));
    }

    @Test
    void locVaThongKe_theoChiNhanh_congLaiBangTong() {
        moChiNhanh2();
        jdbc.update("INSERT INTO hoa_don_chi_nhanh (id_hoa_don, id_chi_nhanh) SELECT TOP 3 id, ? FROM hoa_don WHERE trang_thai = 6 ORDER BY id DESC", cn2);
        long tatCa = hoaDon.demTheoTrangThai(null, null, null, null).get("tatCa");
        long o1 = hoaDon.demTheoTrangThai(null, null, null, null, null, chinh).get("tatCa");
        long o2 = hoaDon.demTheoTrangThai(null, null, null, null, null, cn2).get("tatCa");
        assertEquals(3, o2);
        assertEquals(tatCa, o1 + o2);
        var ds = hoaDon.getDanhSachCoLoc(null, null, null, null, null, null, cn2, PageRequest.of(0, 10)).getContent();
        assertTrue(ds.size() == 3 && ds.stream().allMatch(h -> "Chi nhánh thử".equals(h.getTenChiNhanh())));

        java.time.LocalDate tu = java.time.LocalDate.now().minusYears(1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> theo = (List<Map<String, Object>>) thongKe.tongHop(tu, null, null).get("theoChiNhanh");
        assertEquals(2, theo.size());
        assertEquals(chinh, theo.get(0).get("id"));
        assertEquals(3L, theo.get(1).get("soDon"));
        assertTrue((Long) theo.get(1).get("doanhThu") > 0);
        assertEquals(0L, ((Number) thongKe.tongHop(tu, null, null, cn2).get("soHetHang")).longValue(), "món chưa từng có ở chi nhánh không tính là hết hàng");
    }

    @Test
    void ngungChiNhanh_chiKhiDaTrong() {
        moChiNhanh2();
        assertThrows(ApiException.class, () -> chiNhanh.doiTrangThai(chinh));
        chuyen(sp1, 1);
        assertTrue(loi(() -> chiNhanh.doiTrangThai(cn2)).getMessage().contains("1 sản phẩm trong kho"));
        kho.tru(cn2, sp1, 1);
        chiNhanh.doiTrangThai(cn2);
        assertEquals(1, kho.dangHoatDong().size());
        assertThrows(ApiException.class, () -> chiNhanh.chuyenNhanVien(idNv, cn2));
        chiNhanh.doiTrangThai(cn2);
        assertEquals(2, kho.dangHoatDong().size());
    }

    @Test
    void chuyenNhanVien_trungLichOChiNhanhMoi_thiChan() {
        moChiNhanh2();
        chiNhanh.chuyenNhanVien(idNv, cn2);
        for (int nv : new int[] {idNv, idNvKhac}) {
            jdbc.update("INSERT INTO lich_lam_viec (id_nhan_vien, id_ca_lam_viec, ngay_lam) VALUES (?, (SELECT TOP 1 id FROM ca_lam_viec ORDER BY id), DATEADD(day, 40, CAST(GETDATE() AS date)))", nv);
        }
        assertTrue(loi(() -> chiNhanh.chuyenNhanVien(idNvKhac, cn2)).getMessage().contains("trùng"));
    }
}
