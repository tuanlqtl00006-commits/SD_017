package com.footstyle.demo.service;

import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.repository.KhachHangRepository;
import com.footstyle.demo.service.YeuThichService.DanhSach;
import com.footstyle.demo.service.YeuThichService.Mon;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Mỗi 30 phút (8:00 - 21:00) so giá và tồn của các món khách yêu thích với lần xem trước: món vừa giảm giá hoặc vừa có hàng lại thì gửi MỘT
 * thư gộp cho khách đã tự bật "Gửi email cho tôi". Mốc so sánh cập nhật theo cả lúc tăng giá, nên hết đợt giảm rồi giảm lại thì vẫn báo.
 */
@Component
@RequiredArgsConstructor
public class YeuThichBaoTin {

    private static final Logger log = LoggerFactory.getLogger(YeuThichBaoTin.class);

    private final YeuThichService yeuThich;
    private final CuaHangService cuaHang;
    private final KhachHangRepository khachRepo;
    private final MailService mail;

    @Scheduled(initialDelay = 3 * 60_000L, fixedDelay = 30 * 60_000L)
    public void chay() {
        try {
            int so = chay(LocalTime.now(ZoneId.of("Asia/Ho_Chi_Minh")));
            if (so > 0) log.info("Đã báo món yêu thích giảm giá / có hàng lại cho {} khách.", so);
        } catch (RuntimeException e) {
            log.warn("Chưa xem được các món yêu thích, lần sau thử lại: {}", e.getMessage());
        }
    }

    /** Số khách được gửi thư. */
    int chay(LocalTime gio) {
        if (gio.isBefore(HangThanhVienTuDong.TU_GIO) || !gio.isBefore(HangThanhVienTuDong.DEN_GIO)) return 0;
        Map<Integer, DanhSach> tatCa = yeuThich.tatCa();
        if (tatCa.values().stream().allMatch(d -> d.ds().isEmpty())) return 0;
        Map<Integer, Map<String, Object>> sanPham = new HashMap<>();
        for (Map<String, Object> sp : cuaHang.danhSachSanPham(null, null, null, null, null, null)) sanPham.put((Integer) sp.get("id"), sp);
        int so = 0;
        for (Map.Entry<Integer, DanhSach> e : tatCa.entrySet()) {
            List<String> tin = new ArrayList<>();
            Map<Integer, Mon> moi = new HashMap<>();
            for (Mon m : e.getValue().ds()) {
                Map<String, Object> sp = sanPham.get(m.id());
                if (sp == null) continue; // ngừng bán
                long gia = ((Number) sp.get("giaBanMin")).longValue();
                boolean het = ((Number) sp.get("tongSoLuongTon")).longValue() <= 0;
                String t = tin((String) sp.get("tenSanPham"), m, gia, het);
                if (t != null) tin.add(t);
                // Đang hết hàng thì giữ mốc giá cũ: có hàng lại với giá rẻ hơn vẫn báo được mức giảm
                moi.put(m.id(), m.thay(het || gia <= 0 ? m.giaThay() : Long.valueOf(gia), het));
            }
            yeuThich.ghiDaThay(e.getKey(), moi); // ghi trước khi gửi: ghi lỗi thì không gửi lặp lại mỗi 30 phút
            if (tin.isEmpty() || !e.getValue().baoMail()) continue;
            KhachHang kh = khachRepo.findById(e.getKey()).orElse(null);
            if (kh == null || !MailService.coEmail(kh) || Integer.valueOf(0).equals(kh.getTrangThai())) continue;
            mail.guiMonYeuThich(kh.getHoTen(), kh.getEmail(), tin);
            so++;
        }
        return so;
    }

    /** Dòng tin của một món, null nếu không có gì mới. */
    static String tin(String ten, Mon m, long gia, boolean het) {
        if (het || gia <= 0) return null;
        boolean giam = m.giaThay() != null && gia < m.giaThay();
        if (!giam && !m.hetThay()) return null;
        String giaMoi = GiaoCaService.dinhDangTien(java.math.BigDecimal.valueOf(gia));
        String chu = giam ? "giảm từ " + GiaoCaService.dinhDangTien(java.math.BigDecimal.valueOf(m.giaThay())) + " còn " + giaMoi : "giá từ " + giaMoi;
        return ten + ": " + (m.hetThay() ? "có hàng lại, " : "") + chu;
    }
}
