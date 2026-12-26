package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.footstyle.demo.KhoGia;
import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.repository.KhachHangRepository;
import com.footstyle.demo.service.YeuThichService.MonRequest;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Yêu thích theo tài khoản và thư báo giảm giá / có hàng lại. */
class YeuThichTest {

    @TempDir
    Path thuMuc;

    private static List<Integer> ids(YeuThichService.DanhSach d) {
        return d.ds().stream().map(YeuThichService.Mon::id).toList();
    }

    @Test
    void luuTheoKhach_moLaiMayChuVanCon_gopGiuMocCu() {
        YeuThichService s = new YeuThichService(thuMuc.toString());
        s.them(7, new MonRequest(1, 900_000L, false));
        s.gop(7, List.of(new MonRequest(3, 500_000L, true), new MonRequest(1, 100L, false)));
        s.them(8, new MonRequest(2, null, null));
        YeuThichService lai = new YeuThichService(thuMuc.toString());
        assertEquals(List.of(3, 1), ids(lai.cua(7)));
        assertEquals(900_000L, lai.cua(7).ds().get(1).gia(), "đã có thì giữ mốc giá cũ");
        assertEquals(List.of(2), ids(lai.cua(8)));
        lai.bo(7, 3);
        assertEquals(List.of(1), ids(new YeuThichService(thuMuc.toString()).cua(7)));
    }

    @Test
    void baoTin_chiKhiCoThayDoiMoi_vaChiKhachDaBat() {
        YeuThichService s = new YeuThichService(thuMuc.toString());
        for (int k : new int[] {7, 8}) s.gop(k, List.of(new MonRequest(1, 900_000L, false), new MonRequest(2, 500_000L, true)));
        s.datBaoMail(7, true);
        long[] gia = {900_000, 500_000};
        long[] ton = {5, 0};
        CuaHangService cuaHang = new CuaHangService(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null) {
            @Override
            public List<Map<String, Object>> danhSachSanPham(Integer a, Integer b, String c, Long d, Long e, String f) {
                return List.of(Map.of("id", 1, "tenSanPham", "Vợt A", "giaBanMin", gia[0], "tongSoLuongTon", ton[0]),
                        Map.of("id", 2, "tenSanPham", "Vợt B", "giaBanMin", gia[1], "tongSoLuongTon", ton[1]));
            }
        };
        List<String> thu = new ArrayList<>();
        MailService mail = new MailService(null, "", "", "", "FootStyle", "") {
            @Override
            public void guiMonYeuThich(String ten, String email, List<String> tin) {
                thu.add(email + " " + tin);
            }
        };
        YeuThichBaoTin bao = new YeuThichBaoTin(s, cuaHang, KhoGia.tao(KhachHangRepository.class, (t, a) -> {
            if (!"findById".equals(t)) return KhoGia.KHONG_CO;
            KhachHang k = new KhachHang();
            k.setHoTen("Khách");
            k.setEmail("kh" + a[0] + "@vidu.vn");
            return Optional.of(k);
        }), mail);
        LocalTime trua = LocalTime.NOON;
        assertEquals(0, bao.chay(trua), "chưa có gì đổi");
        gia[0] = 700_000;
        ton[1] = 3;
        assertEquals(0, bao.chay(LocalTime.of(23, 0)), "ban đêm không gửi");
        assertEquals(1, bao.chay(trua));
        assertTrue(thu.get(0).startsWith("kh7@"));
        assertTrue(thu.get(0).contains("Vợt A: giảm từ 900.000") && thu.get(0).contains("Vợt B: có hàng lại"), thu.get(0));
        assertEquals(0, bao.chay(trua), "không báo lại tin cũ");
        gia[0] = 900_000;
        assertEquals(0, bao.chay(trua), "tăng giá không báo");
        gia[0] = 700_000;
        assertEquals(1, bao.chay(trua), "đợt giảm sau vẫn báo");
        assertEquals(900_000L, s.cua(7).ds().get(0).gia(), "mốc lúc khách lưu không đổi");
        assertFalse(s.cua(8).baoMail());
    }
}
