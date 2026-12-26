package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.footstyle.demo.entity.TinNhan;
import com.footstyle.demo.security.NguoiDung;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Trợ lý dùng Claude, chạy với máy chủ Claude giả trên máy: không gọi ra ngoài, không tốn tiền. */
class TroLyAiServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final NguoiDung QUAN_LY = new NguoiDung("NV", 1, "NV01", "Nguyễn Hoàng Long", NguoiDung.QUAN_LY, null);
    private static final NguoiDung BAO = new NguoiDung("NV", 3, "NV03", "Lê Quốc Bảo", NguoiDung.NHAN_VIEN, null);

    private HttpServer may;
    private final List<JsonNode> daGui = new ArrayList<>();
    private final List<String> beta = new ArrayList<>();
    private final List<String> dap = new ArrayList<>();
    private int maHttp = 200;
    private String lyDoDung = "end_turn";
    private long choMs;

    @BeforeEach
    void moMay() throws IOException {
        may = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        may.createContext("/", x -> {
            daGui.add(JSON.readTree(x.getRequestBody()));
            beta.add(String.join(",", x.getRequestHeaders().getOrDefault("anthropic-beta", List.of())));
            try {
                Thread.sleep(choMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String chu = dap.isEmpty() ? "{}" : dap.remove(0);
            Object than = maHttp == 200
                    ? Map.of("id", "msg_1", "type", "message", "role", "assistant", "model", "claude-opus-5-6", "stop_reason", lyDoDung,
                            "content", List.of(Map.of("type", "text", "text", chu)), "usage", Map.of("input_tokens", 10, "output_tokens", 5))
                    : Map.of("type", "error", "error", Map.of("type", "authentication_error", "message", "sai khóa"));
            byte[] b = JSON.writeValueAsBytes(than);
            x.getResponseHeaders().add("content-type", "application/json");
            x.sendResponseHeaders(maHttp, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        may.start();
    }

    @AfterEach
    void tatMay() {
        may.stop(0);
    }

    private TroLyClaude claude(String khoa, int toiDa, int choGiay) {
        return new TroLyClaude(khoa, "claude-opus-5-6", toiDa, choGiay, "http://127.0.0.1:" + may.getAddress().getPort());
    }

    private static TroLyAiService ai(TroLyClaude c) {
        return new TroLyAiService(c, new TroLyAoServiceTest().troLy, new TroLyNoiBoServiceTest().troLy);
    }

    private static String khach(String noiDung, String ids, String hanhDong) {
        return "{\"noiDung\":" + JSON.valueToTree(noiDung) + ",\"idSanPham\":[" + ids + "],\"hanhDong\":\"" + hanhDong + "\"}";
    }

    private static TinNhan tin(int loai, String s) {
        TinNhan t = new TinNhan();
        t.setLoaiNguoiGui(loai);
        t.setNoiDung(s);
        return t;
    }

    @Test
    void khongCoKhoa_khongGoiRaNgoai() {
        assertNull(ai(claude("", 10, 5)).choKhach("vợt nào hợp đánh đôi", List.of()));
        assertTrue(daGui.isEmpty());
    }

    @Test
    void traLoi_guiDuLieuThat_vaChiHienTheConHang() {
        dap.add(khach("**Nanoflare 700** nhẹ đầu, giá 2.601.000 ₫, hợp đánh đôi.", "2,5,99,2", "KHONG"));
        TroLyAoService.TraLoi tl = ai(claude("k", 10, 5)).choKhach("mình hay đánh đôi thì lấy cây nào ổn", List.of());
        assertEquals("Nanoflare 700 nhẹ đầu, giá 2.601.000 ₫, hợp đánh đôi.", tl.noiDung());
        assertEquals(List.of(2), tl.sanPham(), "5 hết hàng, 99 không có thật, 2 bị lặp");
        assertFalse(tl.chuyenNhanVien());

        JsonNode g = daGui.get(0);
        assertEquals("claude-opus-5-6", g.get("model").asText());
        assertEquals("low", g.get("output_config").get("effort").asText());
        assertEquals("json_schema", g.get("output_config").get("format").get("type").asText());
        assertEquals("default", g.get("fallbacks").asText());
        assertTrue(beta.get(0).contains("server-side-fallback-2026-07-01"));
        assertEquals("ephemeral", g.get("system").get(0).get("cache_control").get("type").asText());
        String duLieu = g.get("system").get(0).get("text").asText();
        assertTrue(duLieu.contains("[2] Vợt cầu lông Yonex Nanoflare 700"));
        assertTrue(duLieu.contains("2.601.000"), "giá sau đợt giảm");
        assertTrue(duLieu.contains("PGG01"));
        assertFalse(duLieu.contains("PGG02"), "phiếu cá nhân không gửi");
        assertFalse(duLieu.contains("HD12"));
        assertFalse(duLieu.contains("0901000001"), "SĐT khách không gửi");
        assertTrue(duLieu.contains("Số 15 Trần Phú"));
    }

    @Test
    void cauCanChinhXac_vaNutGoiY_khongHoiClaude() {
        TroLyAiService a = ai(claude("k", 10, 5));
        for (String s : List.of("đơn HD12 tới đâu rồi", "cho mình gặp nhân viên", "Vợt dưới 3 triệu", "Khuyến mãi hôm nay", "Chọn đơn hàng của tôi", "   ")) {
            assertNull(a.choKhach(s, List.of()), s);
        }
        assertTrue(daGui.isEmpty());
    }

    @Test
    void soTienLa_thiBoCauTraLoi() {
        TroLyAiService a = ai(claude("k", 10, 5));
        dap.add(khach("Nanoflare 700 chỉ còn 1.990.000 ₫ thôi ạ.", "2", "KHONG"));
        assertNull(a.choKhach("nanoflare giảm nữa không", List.of()));
        dap.add(khach("Với 3 triệu bạn lấy được Nanoflare 700 giá 2.601.000 ₫.", "2", "KHONG"));
        assertNotNull(a.choKhach("mình có 3tr thì mua gì", List.of()), "3 triệu là số khách tự nói");
        assertEquals(Set.of(3_500_000L, 1_500_000L, 500_000L, 2_601_000L), TroLyAiService.soTien("3,5 triệu, 1tr5, 500k và 2.601.000 ₫, vợt 4U căng 10 kg"));
    }

    @Test
    void hanhDong_gapNhanVien_vaChonDon() {
        TroLyAiService a = ai(claude("k", 10, 5));
        dap.add(khach("Mình chuyển bạn sang người hỗ trợ nhé.", "", "GAP_NHAN_VIEN"));
        assertTrue(a.choKhach("làm ăn kiểu gì vậy, bực quá", List.of()).chuyenNhanVien());
        dap.add(khach("Bạn chọn đơn trong danh sách nhé.", "", "CHON_DON"));
        assertTrue(a.choKhach("hàng của mình bao giờ tới", List.of()).goiY().contains(TroLyAoService.GOI_Y_CHON_DON));
    }

    @Test
    void nguCanh_cheThongTinRieng_vaBoNoiDungDon() {
        List<TroLyClaude.Luot> l = TroLyAiService.nguCanh(List.of(
                tin(TinNhan.TRO_LY_AO, "Xin chào Lan!"),
                tin(TinNhan.KHACH, "sđt mình 0901 000 001, mail lan@gmail.com, thẻ 9704 1234 5678 9012"),
                tin(TinNhan.TRO_LY_AO, "Đơn HD12 (đặt online):\n• Tổng thanh toán: 2.631.000 ₫"),
                tin(TinNhan.HE_THONG, "tin hệ thống"),
                tin(TinNhan.KHACH, "còn cây nào rẻ hơn"),
                tin(TinNhan.TRO_LY_AO, "Có ạ.\n[[SP:2,3]]")));
        assertEquals("số [số điện thoại] không khớp", TroLyAiService.che("số 0988***111 không khớp"));
        assertEquals(4, l.size());
        assertTrue(l.get(0).nguoiHoi(), "lượt đầu phải là khách");
        assertEquals("sđt mình [số điện thoại], mail [email], thẻ [dãy số]", l.get(0).noiDung());
        assertFalse(l.get(1).noiDung().contains("HD12"));
        assertEquals("Có ạ.", l.get(3).noiDung());
        List<TinNhan> dai = new ArrayList<>();
        for (int i = 0; i < 30; i++) dai.add(tin(i % 2 == 0 ? TinNhan.KHACH : TinNhan.TRO_LY_AO, "tin " + i));
        assertEquals(TroLyAiService.SO_LUOT_NGU_CANH, TroLyAiService.nguCanh(dai).size());
    }

    @Test
    void saiKhoa_thiDungLuat_vaNghiMotLucRoiMoiGoiLai() {
        TroLyClaude c = claude("k", 10, 5);
        Instant luc = Instant.parse("2026-10-16T03:00:00Z");
        c.datDongHo(Clock.fixed(luc, CaLamMau.VN));
        TroLyAiService a = ai(c);
        maHttp = 401;
        assertNull(a.choKhach("vợt nào bền", List.of()));
        assertNull(a.choKhach("vợt nào bền", List.of()));
        assertEquals(1, daGui.size(), "đang nghỉ thì không gọi lại, khách không phải chờ");
        maHttp = 200;
        dap.add(khach("Bạn xem thử nhé.", "1", "KHONG"));
        c.datDongHo(Clock.fixed(luc.plus(Duration.ofMinutes(6)), CaLamMau.VN));
        assertNotNull(a.choKhach("vợt nào bền", List.of()));
    }

    @Test
    void trangThai_choQuanLyBietKhoaSaiHayHetTien_vaThuLaiDuoc() {
        assertFalse(claude("", 10, 5).trangThai().bat());
        TroLyClaude c = claude("k", 10, 5);
        assertNull(c.trangThai().loi());
        maHttp = 401;
        assertEquals("Khóa API không đúng hoặc đã bị thu hồi.", c.thu().loi());
        maHttp = 200;
        dap.add("{\"traLoi\":\"ok\"}");
        TroLyClaude.TrangThai t = c.thu(); // không phải chờ hết thời gian nghỉ
        assertNull(t.loi());
        assertNotNull(t.chayDuocLuc());
        assertEquals(2, t.daDungHomNay());
        assertTrue(TroLyClaude.lyDo(400, "Your credit balance is too low to access the API").contains("hết tiền"));
        assertTrue(TroLyClaude.lyDo(529, "overloaded").contains("đang bận"));
    }

    @Test
    void moTaSanPham_chiGuiThuocTinhCoThat_boBanNhapCoSoBia() {
        MoTaSanPhamAiService s = new MoTaSanPhamAiService(claude("k", 10, 5));
        MoTaSanPhamAiService.YeuCau yc = new MoTaSanPhamAiService.YeuCau("Yonex Astrox 99 Pro", "Vợt cầu lông", "Yonex", "Nhật Bản", "Carbon", "Cứng", "Không áp dụng");
        dap.add("{\"moTa\":\"Astrox 99 Pro là cây vợt **thân cứng**.\"}");
        assertEquals("Astrox 99 Pro là cây vợt thân cứng.", s.viet(yc).moTa());
        String gui = daGui.get(0).get("messages").toString();
        assertTrue(gui.contains("Độ cứng thân: Cứng"));
        assertFalse(gui.contains("Không áp dụng"));
        dap.add("{\"moTa\":\"Astrox 99 Pro căng được tới 13 kg.\"}");
        assertTrue(org.junit.jupiter.api.Assertions.assertThrows(com.footstyle.demo.exception.ApiException.class, () -> s.viet(yc)).getMessage().contains("con số"));
        org.junit.jupiter.api.Assertions.assertThrows(com.footstyle.demo.exception.ApiException.class,
                () -> s.viet(new MoTaSanPhamAiService.YeuCau(" ", "Vợt", null, null, null, null, null)));
        org.junit.jupiter.api.Assertions.assertThrows(com.footstyle.demo.exception.ApiException.class,
                () -> new MoTaSanPhamAiService(claude("", 10, 5)).viet(yc));
        assertEquals(2, daGui.size());
    }

    @Test
    void quaGio_traLoiHong_tuChoi_deuDungLuat() {
        choMs = 1500;
        assertNull(ai(claude("k", 10, 1)).choKhach("vợt nào bền", List.of()));
        choMs = 0;
        dap.clear();
        dap.add("không phải json");
        assertNull(ai(claude("k", 10, 5)).choKhach("vợt nào bền", List.of()));
        lyDoDung = "refusal";
        dap.add(khach("abc", "", "KHONG"));
        assertNull(ai(claude("k", 10, 5)).choKhach("vợt nào bền", List.of()));
    }

    @Test
    void hetLuotTrongNgay_thiKhongGoiNua() {
        TroLyAiService a = ai(claude("k", 2, 5));
        for (int i = 0; i < 3; i++) {
            dap.add(khach("Chào bạn.", "", "KHONG"));
            assertEquals(i < 2, a.choKhach("vợt nào bền", List.of()) != null);
        }
        assertEquals(2, daGui.size());
    }

    @Test
    void nhanVien_claudeChiDoanY_soLieuVaQuyenVanTheoPhanMem() {
        TroLyAiService a = ai(claude("k", 10, 5));
        assertTrue(a.choNhanVien("doanh thu hôm nay", QUAN_LY).noiDung().startsWith("Doanh thu hôm nay"));
        assertTrue(daGui.isEmpty(), "luật hiểu rồi thì không hỏi Claude");

        dap.add("{\"lenh\":\"DOANH_THU_HOM_NAY\",\"tenSanPham\":\"\"}");
        assertTrue(a.choNhanVien("nay tiệm mình kiếm được nhiêu rồi", QUAN_LY).noiDung().startsWith("Doanh thu hôm nay"));
        assertFalse(daGui.get(0).toString().contains("2.000.000"), "số liệu không gửi đi");
        dap.add("{\"lenh\":\"DOANH_THU_HOM_NAY\",\"tenSanPham\":\"\"}");
        assertTrue(a.choNhanVien("nay tiệm mình kiếm được nhiêu rồi", BAO).noiDung().startsWith("Doanh thu toàn cửa hàng chỉ Quản lý xem được"));
        dap.add("{\"lenh\":\"TON_KHO\",\"tenSanPham\":\"astrox 99\"}");
        assertTrue(a.choNhanVien("trong tủ mấy cây 99 pro nhỉ", BAO).noiDung().startsWith("Tồn kho (2 phân loại, tổng 23)"));
        dap.add("{\"lenh\":\"KHONG_RO\",\"tenSanPham\":\"\"}");
        assertTrue(a.choNhanVien("trời đẹp ghê", BAO).noiDung().startsWith("Mình chưa hiểu"));
    }

    @Test
    void moiLenhNoiBo_deuCoCauPhanMemHieu() {
        TroLyNoiBoService nb = new TroLyNoiBoServiceTest().troLy;
        for (TroLyAiService.LenhNoiBo l : TroLyAiService.LenhNoiBo.values()) {
            if (l.cauHoi == null) continue;
            TroLyNoiBoService.TraLoi tl = nb.traLoi(l.cauHoi, QUAN_LY);
            assertFalse(TroLyNoiBoService.chuaHieu(tl), l.name());
            if (l.name().startsWith("CACH_")) assertEquals(tl.noiDung(), nb.huongDan(" " + BanHangService.boDau(l.cauHoi) + " ", QUAN_LY).noiDung(), l.name());
        }
    }
}
