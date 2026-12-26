package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.footstyle.demo.KhoGia;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.LichSuHoaDon;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.LichSuHoaDonRepository;
import com.footstyle.demo.repository.LichSuThanhToanRepository;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Gửi đơn sang GHN và kéo trạng thái về, với máy chủ GHN giả chạy trên máy (không gọi ra ngoài). */
class GhnServiceTest {

    private final ObjectMapper json = new ObjectMapper();
    private final HoaDonKhoGia kho = new HoaDonKhoGia();
    private final List<JsonNode> daGui = new ArrayList<>();
    private String trangThaiGhn = "ready_to_pick";
    private int soLanHoi;
    private HttpServer may;
    private GhnClient ghn;
    private GhnService service;
    private GhnTheoDoi theoDoi;

    @BeforeEach
    void mo() throws Exception {
        may = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        may.createContext("/", x -> {
            String p = x.getRequestURI().getPath();
            String kq;
            int ma = 200;
            if (!"tk".equals(x.getRequestHeaders().getFirst("Token")) || !"99".equals(x.getRequestHeaders().getFirst("ShopId"))) {
                ma = 401;
                kq = "{\"code\":401,\"message\":\"Token is not valid!\"}";
            } else if (p.endsWith("/province/all")) {
                kq = data("[{\"_id\":1,\"name\":\"Hà Nội\",\"extension_names\":[\"TP Hà Nội\"]},{\"_id\":2,\"name\":\"Bắc Ninh\"}]");
            } else if (p.endsWith("/all-by-province-id")) {
                kq = data("[{\"_id\":11,\"name\":\"Phường Từ Liêm\"},{\"_id\":12,\"name\":\"Phường Sơn Tây\"},{\"_id\":13,\"name\":\"Xã Sơn Tây\"}]");
            } else if (p.endsWith("/create")) {
                daGui.add(json.readTree(x.getRequestBody().readAllBytes()));
                kq = data("{\"order_code\":\"LAD" + daGui.size() + "\",\"total_fee\":20900}");
            } else if (p.endsWith("/switch-status/cancel")) {
                trangThaiGhn = "cancel";
                kq = data("[]");
            } else {
                soLanHoi++;
                kq = data("{\"status\":\"" + trangThaiGhn + "\"}");
            }
            byte[] b = kq.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(ma, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        may.start();
        String url = "http://127.0.0.1:" + may.getAddress().getPort();
        ghn = new GhnClient("tk", "99", url);
        LichSuHoaDonRepository ls = KhoGia.tao(LichSuHoaDonRepository.class, (t, a) -> switch (t) {
            case "findByHoaDon_IdOrderByThoiGianAscIdAsc" -> kho.lichSu;
            case "save" -> {
                kho.lichSu.add((LichSuHoaDon) a[0]);
                yield a[0];
            }
            default -> KhoGia.KHONG_CO;
        });
        HoaDonRepository hd = KhoGia.tao(HoaDonRepository.class, (t, a) -> switch (t) {
            case "findById" -> Optional.of(kho.hd);
            case "findFirstByMaHoaDonIgnoreCase" -> "HD01".equals(a[0]) ? Optional.of(kho.hd) : Optional.empty();
            case "findByTrangThaiAndNgayTaoBetween" -> a[0].equals(kho.hd.getTrangThai()) ? List.of(kho.hd) : List.of();
            case "save" -> a[0];
            default -> KhoGia.KHONG_CO;
        });
        service = new GhnService(ghn, hd, KhoGia.tao(HoaDonChiTietRepository.class, (t, a) -> kho.dong), ls,
                KhoGia.tao(LichSuThanhToanRepository.class, (t, a) -> kho.thanhToan), kho.service);
        theoDoi = new GhnTheoDoi(ghn, service, hd, ls, null);
        kho.hd.setTrangThai(HoaDon.DA_XAC_NHAN);
        kho.hd.setNgayTao(LocalDateTime.of(2026, 12, 26, 10, 45));
        kho.hd.setHoTenNguoiNhan("Trần Minh");
        kho.hd.setSdtNguoiNhan("0987654321");
        kho.hd.setDiaChiGiaoHang("Số 5, ngõ 2, Phường Từ Liêm, Thành phố Hà Nội");
        XacThuc.dat(NGUOI);
    }

    private static final NguoiDung NGUOI = new NguoiDung(NguoiDung.LOAI_NHAN_VIEN, 3, "NV03", "Nhân viên thử", NguoiDung.NHAN_VIEN, null);

    @AfterEach
    void dong() {
        may.stop(0);
        XacThuc.xoa();
    }

    private static String data(String d) {
        return "{\"code\":200,\"message\":\"Success\",\"data\":" + d + "}";
    }

    private VanDonGhn vanDon() {
        return VanDonGhn.tu(kho.lichSu, ghn);
    }

    @Test
    void guiDon_dungDiaChiMoi_codConLai_donSangChoGiao_khongGuiHaiLan() {
        service.guiDon(1);
        JsonNode g = daGui.get(0);
        assertEquals("HD01-2612261045", g.path("client_order_code").asText());
        assertEquals("Phường Từ Liêm", g.path("to_ward_name").asText());
        assertEquals("Hà Nội", g.path("to_province_name").asText());
        assertTrue(g.path("is_new_to_address").asBoolean());
        assertEquals("Số 5, ngõ 2", g.path("to_address").asText());
        assertEquals(500_000, g.path("cod_amount").asLong());
        assertEquals(HoaDon.CHO_LAY_HANG, kho.hd.getTrangThai());
        assertEquals("LAD1", vanDon().ma());
        assertEquals("Giao Hàng Nhanh", kho.hd.getDonViVanChuyen());
        assertThrows(ApiException.class, () -> service.guiDon(1));
        assertEquals(1, daGui.size());
    }

    @Test
    void ghnGoiVe_khongTinNoiDungTin_hoiLaiGhn_diTungBuocToiDaGiao() {
        service.guiDon(1);
        assertFalse(theoDoi.ghnGoiVe("MA_LA", "HD01-2612261045"), "mã không phải của đơn");
        assertFalse(theoDoi.ghnGoiVe("LAD1", "HD77-1"));
        assertEquals(0, soLanHoi);
        assertTrue(theoDoi.ghnGoiVe("LAD1", "HD01-2612261045"));
        assertEquals(HoaDon.CHO_LAY_HANG, kho.hd.getTrangThai(), "GHN nói chưa lấy hàng thì đơn giữ nguyên dù ai gọi vào");
        trangThaiGhn = "delivered";
        theoDoi.tuHoi();
        assertEquals(HoaDon.DA_GIAO, kho.hd.getTrangThai());
        assertTrue(kho.lichSu.stream().anyMatch(l -> "Đang giao hàng".equals(l.getHanhDong())), "đi qua Đang giao hàng");
        assertTrue(kho.thanhToan.isEmpty(), "giao xong chưa có nghĩa là đã nhận tiền COD");
        int hoi = soLanHoi;
        assertFalse(service.capNhat(1), "vận đơn đã kết thúc thì thôi hỏi");
        assertEquals(hoi, soLanHoi);
    }

    @Test
    void hoanHang_donThanhGiaoThatBai_giaoChuaDuocThiChiBao() {
        service.guiDon(1);
        trangThaiGhn = "delivery_fail";
        service.capNhat(1);
        assertEquals(HoaDon.DANG_GIAO, kho.hd.getTrangThai());
        assertTrue(vanDon().canXuLy());
        trangThaiGhn = "returned";
        service.capNhat(1);
        assertEquals(HoaDon.GIAO_THAT_BAI, kho.hd.getTrangThai());
    }

    @Test
    void huyVanDonBenGhn_donGiuNguyen_guiLaiDuocBangMaKhac() {
        service.guiDon(1);
        trangThaiGhn = "cancel";
        service.capNhat(1);
        assertEquals(HoaDon.CHO_LAY_HANG, kho.hd.getTrangThai());
        service.guiDon(1);
        assertEquals("HD01-2612261045-2", daGui.get(1).path("client_order_code").asText());
        assertEquals("LAD2", vanDon().ma());
        assertEquals("ready_to_pick", vanDon().trangThai());
    }

    @Test
    void huyVanDonTuWeb_chiKhiChuaLayHang() {
        service.guiDon(1);
        assertTrue(vanDon().huyDuoc());
        service.huyVanDon(1);
        assertEquals("cancel", vanDon().trangThai());
        assertEquals(HoaDon.CHO_LAY_HANG, kho.hd.getTrangThai());
        assertThrows(ApiException.class, () -> service.huyVanDon(1));
        service.guiDon(1);
        trangThaiGhn = "picked";
        service.capNhat(1);
        assertThrows(ApiException.class, () -> service.huyVanDon(1), "GHN đã lấy hàng");
        assertEquals("picked", vanDon().trangThai());
    }

    @Test
    void khongGuiDuoc_baoRoLyDo() {
        kho.hd.setTrangThai(HoaDon.CHO_XAC_NHAN);
        assertThrows(ApiException.class, () -> service.guiDon(1));
        kho.hd.setTrangThai(HoaDon.DA_XAC_NHAN);
        for (String dc : new String[] {"Hà Nội", "Số 5, Phường Không Có, Hà Nội", "Số 5, Sơn Tây, Hà Nội", "Số 5, Phường A, Tỉnh Lạ"}) {
            kho.hd.setDiaChiGiaoHang(dc);
            assertThrows(ApiException.class, () -> service.guiDon(1), dc);
        }
        assertTrue(daGui.isEmpty());
        assertNull(vanDon());
        assertFalse(new GhnClient("", "99", "x").bat());
        String sai = assertThrows(ApiException.class, () -> new GhnClient("sai", "99", "http://127.0.0.1:" + may.getAddress().getPort()).thu()).getMessage();
        assertTrue(sai.contains("Token"));
        assertFalse(sai.contains("sai\""));
    }

    @Test
    void khachChiCoMaDon_khongThayMaVanDon() {
        Map<String, Object> don = Map.of("chiTietDon", Map.of("hoaDon", new java.util.HashMap<>(Map.of("vanDon", "LAD1"))));
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> kq = (Map<String, Map<String, Object>>) CuaHangService.cheThongTinCaNhan(don).get("chiTietDon");
        assertNull(kq.get("hoaDon").get("vanDon"));
    }
}
